package com.miroir.application.reporting;

import static com.miroir.domain.shared.Values.*;

import com.miroir.application.billing.BillingSupport;
import com.miroir.application.shared.*;
import com.miroir.domain.reporting.*;

import java.time.*;
import java.util.*;

public final class RevenueReportSupport {
    private final ReadStore store;
    private final BillingSupport billing;

    public RevenueReportSupport(ReadStore s, BillingSupport b) {
        store = s;
        billing = b;
    }

    private Date parse(String key, boolean end) {
        try {
            if (!key.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) throw new IllegalArgumentException();
            int year = Integer.parseInt(key.substring(0, 4)),
                    month = Integer.parseInt(key.substring(5, 7)),
                    day = Integer.parseInt(key.substring(8, 10));
            if (day < 1 || day > 31) throw new IllegalArgumentException();
            return Date.from(
                    LocalDate.of(year, month, 1)
                            .plusDays(day - 1 + (end ? 1 : 0))
                            .atStartOfDay(CustomerWindow.ZONE)
                            .toInstant());
        } catch (Exception e) {
            throw new ApiFailure(400, "Khoảng ngày doanh thu không hợp lệ.");
        }
    }

    public Map<String, Object> report(
            com.miroir.application.reporting.query.RevenuePeriodQuery inputQuery) {
        var q = inputQuery;
        String today = CustomerWindow.key(now());
        Date
                from =
                        parse(
                                str(q.from()).isEmpty()
                                        ? today.substring(0, 7) + "-01"
                                        : str(q.from()),
                                false),
                to = parse(str(q.to()).isEmpty() ? today : str(q.to()), true);
        if (!from.before(to)) throw new ApiFailure(400, "Khoảng ngày doanh thu không hợp lệ.");
        if (to.getTime() - from.getTime() > 366 * 86400000L)
            throw new ApiFailure(400, "Khoảng báo cáo tối đa là 366 ngày.");
        var report =
                RevenuePolicy.summarize(
                        store.find(
                                "payment_orders",
                                m("status", "paid", "paidAt", m("$gte", from, "$lt", to)),
                                m(),
                                0,
                                0),
                        store.find("shop_owners", m(), m(), 0, 0),
                        store.find("shops", m(), m(), 0, 0),
                        store.find("billing_invoices", m(), m(), 0, 0),
                        billing.plans());
        report.put(
                "range",
                m(
                        "from",
                        from,
                        "toExclusive",
                        to,
                        "fromKey",
                        CustomerWindow.key(from),
                        "toKey",
                        CustomerWindow.key(new Date(to.getTime() - 1)),
                        "timezone",
                        "Asia/Ho_Chi_Minh"));
        return report;
    }
}
