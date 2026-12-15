package com.miroir.domain.reporting;

import java.time.*;
import java.util.*;

public record CustomerWindow(Date start, Date end, Date today, int days, String month) {
    public static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    public static Date dayStart(Date date) {
        return Date.from(
                date.toInstant().atZone(ZONE).toLocalDate().atStartOfDay(ZONE).toInstant());
    }

    public static String key(Date date) {
        return date.toInstant().atZone(ZONE).toLocalDate().toString();
    }

    public static CustomerWindow trailing(int days, Date now) {
        Date today = dayStart(now);
        return new CustomerWindow(
                new Date(today.getTime() - (days - 1) * 86400000L), now, today, days, null);
    }

    public static CustomerWindow report(String range, String month, Date now) {
        if (month == null || month.isEmpty()) return trailing(ShopAnalyticsPolicy.days(range), now);
        try {
            if (!month.matches("[0-9]{4}-(0[1-9]|1[0-2])")
                    || month.compareTo("2000-01") < 0
                    || month.compareTo(key(now).substring(0, 7)) > 0)
                throw new IllegalArgumentException();
            var first = YearMonth.parse(month).atDay(1).atStartOfDay(ZONE);
            Date start = Date.from(first.toInstant()),
                    next = Date.from(first.plusMonths(1).toInstant()),
                    end = new Date(Math.min(now.getTime(), next.getTime() - 1));
            int days =
                    (int)
                                    java.time.temporal.ChronoUnit.DAYS.between(
                                            first.toLocalDate(),
                                            end.toInstant().atZone(ZONE).toLocalDate())
                            + 1;
            return new CustomerWindow(start, end, dayStart(now), days, month);
        } catch (Exception e) {
            throw new IllegalArgumentException("Tháng thống kê không hợp lệ.");
        }
    }
}
