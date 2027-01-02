package com.venuelookup.venues.service;

import java.net.URI;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.venuelookup.venues.dto.ReviewedBudgetUpdate;
import com.venuelookup.venues.dto.ReviewedBudgetUpdate.Snapshot;
import com.venuelookup.venues.dto.VenueBudgetFloor;

@Service
public class ReviewedBudgetService {
    private final JdbcTemplate jdbc;
    private final ReviewedFitService mapping;
    public ReviewedBudgetService(JdbcTemplate jdbc, ReviewedFitService mapping) { this.jdbc=jdbc; this.mapping=mapping; }

    @Transactional
    public Snapshot inspect(UUID admin, UUID venue) {
        mapping.lockAdmin(admin);
        return read(venue,false);
    }

    @Transactional
    public Snapshot update(UUID admin, UUID venue, ReviewedBudgetUpdate request) {
        mapping.lockAdmin(admin);
        // Serialize on venue, then verification, then evidence (same FK order as revocation).
        var listing=mapping.readListing(venue,true);
        if(!"US".equals(listing.country())) throw new ReviewedFitConflictException();
        var recipient=listing.verifiedRecipientId();
        if(recipient!=null && jdbc.queryForList("""
            SELECT g.id FROM enquiry_owner_verifications g JOIN venue_owner_profiles p ON p.id=g.owner_profile_id
            JOIN users u ON u.id=p.user_id
            WHERE g.id=? AND g.venue_id=? AND g.owner_profile_id=? AND u.role='OWNER' FOR SHARE OF g,p,u
            """,UUID.class,recipient,venue,listing.ownerProfileId()).isEmpty()) throw new ReviewedFitConflictException();
        var current=readFloor(venue,listing,true);
        if (!current.listing().equals(request.expectedListing()) ||
                !Objects.equals(current.revision(),request.expectedRevision())) throw new ReviewedFitConflictException();
        if (!Boolean.TRUE.equals(request.independentlyReviewed()))
            throw invalid("independentlyReviewed","Confirm independent review of the exact listing and unconditional USD minimum.");
        if (Boolean.TRUE.equals(request.withdraw())) {
            if (request.floor()!=null) throw invalid("floor","Do not include a floor when withdrawing.");
            jdbc.update("DELETE FROM venue_usd_budget_floors WHERE venue_id=?",venue);
        } else {
            if(recipient==null) throw new ReviewedFitConflictException();
            var f=request.floor();
            validate(f,jdbc.queryForObject("SELECT CURRENT_DATE",LocalDate.class));
            if(current.floor()!=null && f.reviewedOn().isBefore(current.floor().reviewedOn())) throw new ReviewedFitConflictException();
            if(!Objects.equals(current.floor(),f)) jdbc.update("""
                INSERT INTO venue_usd_budget_floors(venue_id,verification_id,minimum_total_usd_cents,source_url,reviewed_on,revision,recorded_by)
                VALUES(?,?,?,?,?,?,?) ON CONFLICT(venue_id) DO UPDATE SET verification_id=EXCLUDED.verification_id,
                minimum_total_usd_cents=EXCLUDED.minimum_total_usd_cents,source_url=EXCLUDED.source_url,reviewed_on=EXCLUDED.reviewed_on,
                revision=EXCLUDED.revision,recorded_by=EXCLUDED.recorded_by,recorded_at=now()
                """,venue,recipient,f.minimumTotalUsdCents().longValueExact(),f.sourceUrl(),f.reviewedOn(),UUID.randomUUID(),admin);
        }
        return read(venue,false);
    }

    private Snapshot read(UUID venue, boolean locked) {
        return readFloor(venue,mapping.readListing(venue,locked),locked);
    }

    private Snapshot readFloor(UUID venue, com.venuelookup.venues.dto.ReviewedFitUpdate.Listing listing, boolean locked) {
        if(!"US".equals(listing.country())) throw new ReviewedFitConflictException();
        return jdbc.query("""
            SELECT revision,minimum_total_usd_cents,source_url,reviewed_on FROM venue_usd_budget_floors WHERE venue_id=?
            """+(locked?" FOR UPDATE":""),(rs,n)->new Snapshot(listing,rs.getObject("revision",UUID.class),
                new VenueBudgetFloor(java.math.BigDecimal.valueOf(rs.getLong("minimum_total_usd_cents")),"USD",rs.getString("source_url"),rs.getObject("reviewed_on",LocalDate.class))),venue)
                .stream().findFirst().orElse(new Snapshot(listing,null,null));
    }

    static void validate(VenueBudgetFloor floor,LocalDate today) {
        if(floor==null || !"USD".equals(floor.currency()) || floor.minimumTotalUsdCents()==null || floor.minimumTotalUsdCents().stripTrailingZeros().scale()>0 || floor.minimumTotalUsdCents().compareTo(java.math.BigDecimal.ONE)<0 || floor.minimumTotalUsdCents().compareTo(java.math.BigDecimal.valueOf(1_000_000_000L))>0)
            throw invalid("floor.minimumTotalUsdCents","Provide the unconditional USD-cent minimum, not an hourly or conditional package price.");
        if(floor.reviewedOn()==null || floor.reviewedOn().isBefore(today.minusDays(90)) || floor.reviewedOn().isAfter(today))
            throw invalid("floor.reviewedOn","Review date must be within the past 90 days.");
        if(!publicSource(floor.sourceUrl())) throw invalid("floor.sourceUrl","Provide a public credential-free HTTPS source without query parameters.");
    }

    private static boolean publicSource(String value) {
        if(value==null || value.length()>2048) return false;
        try {var uri=URI.create(value);return "https".equals(uri.getScheme()) && uri.getHost()!=null &&
            uri.getRawUserInfo()==null && uri.getRawQuery()==null;}
        catch(IllegalArgumentException ex){return false;}
    }
    private static VenueInputException invalid(String field,String message){return new VenueInputException(field,"invalid_value",message);}
}
