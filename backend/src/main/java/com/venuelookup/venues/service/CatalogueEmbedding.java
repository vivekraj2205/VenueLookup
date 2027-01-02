package com.venuelookup.venues.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.HexFormat;

import com.venuelookup.venues.dto.CatalogueCandidatePool;

/** Cache revision gate; relevance vectors are never eligibility, evidence, or authorization. */
final class CatalogueEmbedding {
    static final String MODEL = "minilm-l6-v2-q8-128-i8-v1";
    private CatalogueEmbedding() {}

    static CatalogueCandidatePool.Embedding current(String text, String model, String digest, byte[] vector) {
        if (!MODEL.equals(model) || digest == null || vector == null || vector.length != 384) return null;
        String expected;
        try {
            expected = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
        if (!expected.equals(digest)) return null;
        int max = 0;
        for (byte value : vector) {
            if (value == -128) return null;
            max = Math.max(max, Math.abs((int) value));
        }
        if (max != 127) return null;
        return new CatalogueCandidatePool.Embedding(MODEL, expected, Base64.getEncoder().encodeToString(vector));
    }
}
