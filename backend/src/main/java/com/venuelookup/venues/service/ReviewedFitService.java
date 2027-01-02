package com.venuelookup.venues.service;

import java.net.URI;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.venuelookup.venues.dto.ReviewedFitUpdate;
import com.venuelookup.venues.dto.ReviewedFitUpdate.Listing;
import com.venuelookup.venues.dto.ReviewedFitUpdate.Snapshot;
import com.venuelookup.venues.dto.VenueFitFacts;

/** Private operator workflow. No external fetching, owner outreach or automatic imports. */
@Service
public class ReviewedFitService {
    private final JdbcTemplate jdbc;
    private final com.venuelookup.enquiries.service.OwnerReviewService ownerReviews;
    public ReviewedFitService(JdbcTemplate jdbc, com.venuelookup.enquiries.service.OwnerReviewService ownerReviews) {
        this.jdbc=jdbc; this.ownerReviews=ownerReviews;
    }

    @Transactional
    public Snapshot changeRecipient(UUID admin,UUID venue,com.venuelookup.venues.dto.ReviewedRecipientUpdate request) {
        lockAdmin(admin);
        var listing=readListing(venue,true);
        if(!listing.equals(request.expectedListing()) || !"US".equals(listing.country()) ||
                !Boolean.TRUE.equals(request.independentlyReviewed())) throw new ReviewedFitConflictException();
        if(Boolean.TRUE.equals(request.revoke())) {
            if(listing.verifiedRecipientId()==null) throw new ReviewedFitConflictException();
            ownerReviews.revokeVerification(admin,venue);
        } else {
            if(listing.verifiedRecipientId()!=null) throw new ReviewedFitConflictException();
            ownerReviews.verify(admin,venue,new com.venuelookup.enquiries.dto.OwnerReviewShare.Verification(listing.ownerProfileId(),true));
        }
        return read(venue,false);
    }

    @Transactional
    public Snapshot inspect(UUID admin, UUID venue) {
        lockAdmin(admin);
        return read(venue, false);
    }

    @Transactional
    public Snapshot update(UUID admin, UUID venue, ReviewedFitUpdate request) {
        lockAdmin(admin);
        var current=read(venue,true);
        if (!current.listing().equals(request.expectedListing()) ||
                !Objects.equals(current.revision(),request.expectedRevision())) throw new ReviewedFitConflictException();
        if (!Boolean.TRUE.equals(request.independentlyReviewed()))
            throw invalid("independentlyReviewed","Confirm independent review of the exact room mapping and source facts.");
        if (Boolean.TRUE.equals(request.withdraw())) {
            if(request.facts()!=null) throw invalid("facts","Do not provide facts when withdrawing evidence.");
            if(current.revision()!=null) {
                jdbc.update("DELETE FROM venue_fit_facts WHERE venue_id=?",venue);
                revokeShares(venue);
            }
        } else {
            if(current.listing().verifiedRecipientId()==null) throw new ReviewedFitConflictException();
            // Hold the exact approved owner association until the evidence transaction commits.
            if(jdbc.queryForList("""
                SELECT g.id FROM enquiry_owner_verifications g JOIN venue_owner_profiles p ON p.id=g.owner_profile_id
                JOIN users u ON u.id=p.user_id
                WHERE g.id=? AND g.venue_id=? AND g.owner_profile_id=? AND u.role='OWNER' FOR SHARE OF g,p,u
                """,UUID.class,current.listing().verifiedRecipientId(),venue,current.listing().ownerProfileId()).isEmpty())
                throw new ReviewedFitConflictException();
            var f=request.facts();
            validate(f,current.listing().generalCapacity(),jdbc.queryForObject("SELECT CURRENT_DATE",LocalDate.class));
            if(current.facts()!=null && f.reviewedOn().isBefore(current.facts().reviewedOn()))
                throw new ReviewedFitConflictException();
            if(!Objects.equals(current.facts(),f)) {
                jdbc.update("""
                    INSERT INTO venue_fit_facts(venue_id,banquet_capacity,standing_capacity,capacity_source_url,
                        outside_catering_policy,catering_source_url,catering_conditions,reviewed_on,revision,recorded_by,recorded_at)
                    VALUES (?,?,?,?,?,?,?,?,?,?,now())
                    ON CONFLICT (venue_id) DO UPDATE SET banquet_capacity=EXCLUDED.banquet_capacity,
                        standing_capacity=EXCLUDED.standing_capacity,capacity_source_url=EXCLUDED.capacity_source_url,
                        outside_catering_policy=EXCLUDED.outside_catering_policy,catering_source_url=EXCLUDED.catering_source_url,
                        catering_conditions=EXCLUDED.catering_conditions,reviewed_on=EXCLUDED.reviewed_on,
                        revision=EXCLUDED.revision,recorded_by=EXCLUDED.recorded_by,recorded_at=EXCLUDED.recorded_at
                    """,venue,f.banquetCapacity(),f.standingCapacity(),f.capacitySourceUrl(),f.outsideCateringPolicy(),
                    f.cateringSourceUrl(),f.cateringConditions(),f.reviewedOn(),UUID.randomUUID(),admin);
                revokeShares(venue);
            }
        }
        return read(venue,false);
    }

    void lockAdmin(UUID admin) {
        if(jdbc.queryForList("SELECT id FROM users WHERE id=? AND role='ADMIN' FOR SHARE",UUID.class,admin).isEmpty())
            throw new ReviewedFitConflictException();
    }

    Listing readListing(UUID venue,boolean locked) {
        // On update lock the venue row first. This serializes initial inserts and
        // changes to the exact mapping with the invalidation trigger.
        return jdbc.query("""
            SELECT v.name,v.street_address,v.city,v.state_code,v.country_code,v.capacity,v.updated_at,v.owner_profile_id,
              (SELECT g.id FROM enquiry_owner_verifications g WHERE g.venue_id=v.id AND g.owner_profile_id=v.owner_profile_id) recipient
            FROM venues v WHERE v.id=? AND v.status='APPROVED'
            """+(locked?" FOR UPDATE OF v":""),(rs,n)->new Listing(rs.getObject("owner_profile_id",UUID.class),
                rs.getObject("recipient",UUID.class),rs.getString("name"),rs.getString("street_address"),
                rs.getString("city"),rs.getString("state_code"),rs.getInt("capacity"),rs.getObject("updated_at",OffsetDateTime.class).toInstant().toString(),rs.getString("country_code")),venue)
                .stream().findFirst().orElseThrow(ReviewedFitConflictException::new);
    }

    private Snapshot read(UUID venue,boolean locked) {
        var listing=readListing(venue,locked);
        return jdbc.query("""
            SELECT revision,banquet_capacity,standing_capacity,capacity_source_url,outside_catering_policy,
                   catering_source_url,catering_conditions,reviewed_on FROM venue_fit_facts WHERE venue_id=?
            """+(locked?" FOR UPDATE":""),(rs,n)->new Snapshot(listing,rs.getObject("revision",UUID.class),
                new VenueFitFacts(rs.getObject("banquet_capacity",Integer.class),rs.getObject("standing_capacity",Integer.class),
                    rs.getString("capacity_source_url"),rs.getString("outside_catering_policy"),
                    rs.getString("catering_source_url"),rs.getString("catering_conditions"),rs.getObject("reviewed_on",LocalDate.class))),venue)
                .stream().findFirst().orElse(new Snapshot(listing,null,null));
    }

    private void revokeShares(UUID venue) {
        // Changed evidence requires new consent; old CHECKED status remains historical.
        jdbc.update("""
            DELETE FROM enquiry_owner_shares s USING enquiry_owner_verifications g
              WHERE s.verification_id=g.id AND g.venue_id=?
            """,venue);
    }

    static void validate(VenueFitFacts f,int capacity,LocalDate today) {
        if(f==null || f.reviewedOn()==null || f.reviewedOn().isBefore(today.minusDays(90)) || f.reviewedOn().isAfter(today))
            throw invalid("facts.reviewedOn","Review date must be within the past 90 days.");
        boolean hasCapacity=f.banquetCapacity()!=null||f.standingCapacity()!=null;
        if(!validCapacity(f.banquetCapacity(),capacity)||!validCapacity(f.standingCapacity(),capacity))
            throw invalid("facts.capacity","Layout capacity must be positive and no larger than the approved listing maximum.");
        boolean hasPolicy=f.outsideCateringPolicy()!=null;
        if(!hasCapacity&&!hasPolicy) throw invalid("facts","At least one independently sourced fact is required.");
        if(hasCapacity?!httpsSource(f.capacitySourceUrl()):f.capacitySourceUrl()!=null)
            throw invalid("facts.capacitySourceUrl","Provide a credential-free HTTPS source for capacity, or omit both.");
        if(hasPolicy?(!("ALLOWED".equals(f.outsideCateringPolicy())||"NOT_ALLOWED".equals(f.outsideCateringPolicy()))||
                !httpsSource(f.cateringSourceUrl())):f.cateringSourceUrl()!=null)
            throw invalid("facts.cateringSourceUrl","Provide an allowed policy and credential-free HTTPS source, or omit both.");
        if(f.cateringConditions()!=null&&(!"ALLOWED".equals(f.outsideCateringPolicy())||
                f.cateringConditions().isBlank()||f.cateringConditions().length()>600))
            throw invalid("facts.cateringConditions","Conditions apply only to allowed catering (up to 600 characters).");
    }

    private static boolean validCapacity(Integer value,int capacity){return value==null||(value>0&&value<=capacity);}
    private static boolean httpsSource(String value) {
        if(value==null||value.length()>2048) return false;
        try { var u=URI.create(value);return "https".equals(u.getScheme())&&u.getHost()!=null&&u.getRawUserInfo()==null; }
        catch(IllegalArgumentException ex){return false;}
    }
    private static VenueInputException invalid(String field,String message){return new VenueInputException(field,"invalid_value",message);}
}
