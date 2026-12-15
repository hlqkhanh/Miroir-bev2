package com.miroir.domain.shared;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class OriginPolicyTest {
    @Test
    void preservesLocalExactAndProjectPreviewRules() {
        String frontend = "https://miroir.vercel.app";
        assertTrue(OriginPolicy.allowed(null, frontend));
        assertTrue(OriginPolicy.allowed("http://localhost:5174", frontend));
        assertTrue(OriginPolicy.allowed(frontend, frontend));
        assertTrue(OriginPolicy.allowed("https://miroir-git-feature-team.vercel.app", frontend));
        assertFalse(OriginPolicy.allowed("https://miroir-other.vercel.app.evil.test", frontend));
        assertFalse(OriginPolicy.allowed("https://other.vercel.app", frontend));
        assertFalse(OriginPolicy.allowed("http://miroir-preview.vercel.app", frontend));
    }
}
