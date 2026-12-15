package com.miroir.domain.shared;

import java.net.URI;

public final class OriginPolicy {
    private OriginPolicy() {}

    public static boolean allowed(String origin, String configured) {
        if (origin == null || origin.isEmpty()) return true;
        if (origin.equals(configured)
                || origin.matches("(?i)^https?://(localhost|127[.]0[.]0[.]1)(:[0-9]+)?$"))
            return true;
        try {
            var candidate = URI.create(origin);
            var frontend = URI.create(configured);
            String host = candidate.getHost(), project = frontend.getHost();
            return "https".equals(candidate.getScheme())
                    && "https".equals(frontend.getScheme())
                    && host != null
                    && project != null
                    && host.endsWith(".vercel.app")
                    && project.endsWith(".vercel.app")
                    && host.startsWith(project.substring(0, project.length() - 11) + "-");
        } catch (RuntimeException e) {
            return false;
        }
    }
}
