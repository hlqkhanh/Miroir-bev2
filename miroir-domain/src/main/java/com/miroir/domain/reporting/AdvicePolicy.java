package com.miroir.domain.reporting;

import static com.miroir.domain.shared.Values.*;

import java.text.NumberFormat;
import java.util.*;

/** Native port of the established, evidence-based shop advice rules. */
public final class AdvicePolicy {
    private AdvicePolicy() {}

    private static Object field(Object v, String key) {
        return obj(v).get(key);
    }

    private static Object item(Object v, int index) {
        var list = arr(v);
        return index >= 0 && index < list.size() ? list.get(index) : null;
    }

    private static boolean truthy(Object v) {
        if (v == null || Boolean.FALSE.equals(v)) return false;
        if (v instanceof Number n) return n.doubleValue() != 0 && !Double.isNaN(n.doubleValue());
        return !(v instanceof String s && s.isEmpty());
    }

    private static double num(Object v) {
        return com.miroir.domain.catalog.ProductPolicy.numberValue(v);
    }

    private static String jsString(Object v) {
        if (v == null) return "null";
        if (v instanceof Number n) {
            double value = n.doubleValue();
            if (value == (long) value) return String.valueOf((long) value);
        }
        return str(v);
    }

    private static Object plus(Object a, Object b) {
        return a instanceof String || b instanceof String
                ? jsString(a) + jsString(b)
                : num(a) + num(b);
    }

    private static String money(Object v) {
        var f = NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN"));
        f.setMaximumFractionDigits(3);
        return f.format(truthy(v) ? num(v) : 0) + " ₫";
    }

    private static String percent(Object v) {
        var f = NumberFormat.getNumberInstance(Locale.forLanguageTag("vi-VN"));
        f.setMaximumFractionDigits(1);
        return f.format((truthy(v) ? num(v) : 0) * 100) + "%";
    }

    private static Map<String, Object> evidence(
            Object id, Object label, Object value, Object source, Object formula) {
        return m("id", id, "label", label, "value", value, "source", source, "formula", formula);
    }

    public static Map<String, Object> build(Map<String, Object> dashboard) {
        Object s = dashboard.get("summary"),
                f = dashboard.get("finance"),
                fit = dashboard.get("fitFinder");
        Object feedback = field(fit, "feedback");
        Object paid = (truthy(field(s, "paidOrders")) ? field(s, "paidOrders") : 0);
        Object hasMargin =
                (truthy(
                                (truthy((num(field(f, "eligibleRevenue")) > num(0)))
                                        ? !Objects.equals(field(f, "marginRate"), null)
                                        : (num(field(f, "eligibleRevenue")) > num(0))))
                        ? !truthy(field(f, "missingCostItems"))
                        : (truthy((num(field(f, "eligibleRevenue")) > num(0)))
                                ? !Objects.equals(field(f, "marginRate"), null)
                                : (num(field(f, "eligibleRevenue")) > num(0))));
        Object price =
                m(
                        "id",
                        "pricing",
                        "category",
                        "Giá & lợi nhuận",
                        "priority",
                        "medium",
                        "status",
                        (truthy(hasMargin) ? "observed" : "insufficient"),
                        "title",
                        (truthy(hasMargin)
                                ? "Đánh giá giá bán từ biên lãi gộp"
                                : "Hoàn thiện cơ sở trước khi điều chỉnh giá"),
                        "evidence",
                        List.of(
                                evidence(
                                        "paid-orders",
                                        "Đơn đã thanh toán",
                                        (""
                                                + ""
                                                + jsString(paid)
                                                + " / "
                                                + jsString(field(s, "totalOrders"))
                                                + " đơn"),
                                        "Đơn hàng trong kỳ",
                                        "Số đơn có trạng thái đã thanh toán / tổng đơn được tạo trong kỳ."),
                                evidence(
                                        "aov",
                                        "Giá trị đơn đã trả tiền TB",
                                        (truthy(paid)
                                                ? money(field(s, "averageOrderValue"))
                                                : "Chưa có đơn đã trả tiền"),
                                        "Đơn hàng trong kỳ",
                                        (""
                                                + ""
                                                + jsString(money(field(s, "collectedRevenue")))
                                                + " doanh thu đã thu ÷ "
                                                + jsString(paid)
                                                + " đơn đã thanh toán. Bao gồm phí giao hàng nếu có.")),
                                evidence(
                                        "margin",
                                        "Biên lãi gộp",
                                        (truthy(hasMargin)
                                                ? percent(field(f, "marginRate"))
                                                : "Chưa đủ dữ liệu"),
                                        "Đơn đã giao, giá vốn & hoàn tiền",
                                        (""
                                                + "("
                                                + jsString(money(field(f, "eligibleRevenue")))
                                                + " doanh thu hàng hóa sau hoàn tiền − "
                                                + jsString(money(field(f, "knownCost")))
                                                + " giá vốn đã biết) ÷ doanh thu hàng hóa sau hoàn tiền. Chỉ tính khi đủ"
                                                + " giá vốn."))),
                        "reasoning",
                        (truthy(hasMargin)
                                ? (""
                                        + "Shop ghi nhận "
                                        + jsString(money(field(f, "grossProfit")))
                                        + " lãi gộp trên "
                                        + jsString(money(field(f, "eligibleRevenue")))
                                        + " doanh thu hàng hóa đủ điều kiện. Đây là cơ sở kiểm tra khả năng giảm giá,"
                                        + " nhưng chưa chứng minh mức giá hiện tại tối ưu.")
                                : (""
                                        + "Có "
                                        + jsString(paid)
                                        + " đơn đã thanh toán và "
                                        + jsString(field(f, "missingCostItems"))
                                        + " đơn vị sản phẩm thiếu giá vốn. Chưa có đủ doanh thu đủ điều kiện hoặc giá"
                                        + " vốn để đánh giá biên lãi; không thể kết luận nên tăng hay giảm giá.")),
                        "actions",
                        (truthy(hasMargin)
                                ? List.of(
                                        "Đối chiếu giá vốn và lãi gộp theo từng sản phẩm trước khi chọn mặt hàng điều"
                                                + " chỉnh giá.",
                                        "Nếu thử giá mới, theo dõi lãi gộp và số đơn đã trả tiền của nhóm thử so với"
                                                + " nhóm giữ giá trong cùng thời gian.")
                                : List.of(
                                        "Bổ sung giá vốn tại thời điểm bán và kiểm tra trạng thái giao hàng, thanh"
                                                + " toán.",
                                        "Thu thập đơn đã giao có đủ giá vốn rồi đánh giá lại trước khi thay đổi giá.")),
                        "limitation",
                        "Lãi gộp chưa trừ quảng cáo, vận hành và các phí khác. Chưa có dữ liệu giá đối thủ hoặc"
                                + " thử nghiệm giá để xác định giá tối ưu.",
                        "followUp",
                        "Theo dõi lãi gộp, biên lãi và giá trị đơn đã thanh toán trong kỳ tiếp theo.");
        if (truthy((truthy(hasMargin) ? (num(field(f, "grossProfit")) <= num(0)) : hasMargin))) {
            obj(price).put("priority", "high");
            obj(price).put("title", "Rà soát sản phẩm đang không tạo lãi gộp");
            var actions = new ArrayList<>(arr(field(price, "actions")));
            actions.add(
                    0,
                    "Kiểm tra các dòng hàng có giá bán thấp hơn hoặc bằng giá vốn; tạm hoãn giảm giá thêm cho"
                            + " đến khi làm rõ.");
            obj(price).put("actions", actions);
        }
        Object mismatch = plus(field(feedback, "tooSmall"), field(feedback, "tooLarge"));
        Object size =
                m(
                        "id",
                        "sizing",
                        "category",
                        "Bảng size & độ vừa vặn",
                        "priority",
                        (truthy((truthy(mismatch) ? mismatch : field(fit, "sizeReturnCount")))
                                ? "high"
                                : "medium"),
                        "status",
                        (truthy(field(feedback, "total")) ? "observed" : "insufficient"),
                        "title",
                        (truthy(mismatch)
                                ? "Ưu tiên kiểm tra các phản hồi lệch size"
                                : (truthy(field(feedback, "total"))
                                        ? "Tiếp tục đối chiếu độ chính xác của bảng size"
                                        : "Thu thập phản hồi trước khi sửa bảng size")),
                        "evidence",
                        List.of(
                                evidence(
                                        "fit-feedback",
                                        "Phản hồi chật / rộng",
                                        (""
                                                + ""
                                                + jsString(mismatch)
                                                + " / "
                                                + jsString(field(feedback, "total"))
                                                + " phản hồi"),
                                        "Phản hồi size sau giao hàng",
                                        (""
                                                + ""
                                                + jsString(field(feedback, "tooSmall"))
                                                + " phản hồi chật + "
                                                + jsString(field(feedback, "tooLarge"))
                                                + " phản hồi rộng; "
                                                + jsString(field(feedback, "trueToSize"))
                                                + " phản hồi đúng size."
                                                + jsString(
                                                        (truthy(field(feedback, "total"))
                                                                ? (""
                                                                        + " Tỷ trọng lệch size: "
                                                                        + jsString(
                                                                                percent(
                                                                                        (num(
                                                                                                        mismatch)
                                                                                                / num(
                                                                                                        field(
                                                                                                                feedback,
                                                                                                                "total")))))
                                                                        + ".")
                                                                : ""))
                                                + "")),
                                evidence(
                                        "size-returns",
                                        "Yêu cầu trả do size",
                                        (""
                                                + ""
                                                + jsString(field(fit, "sizeReturnCount"))
                                                + " / "
                                                + jsString(field(fit, "totalReturns"))
                                                + " yêu cầu"),
                                        "Yêu cầu trả hàng tạo trong kỳ",
                                        "Yêu cầu có lý do size/độ vừa vặn ÷ tất cả yêu cầu trả hàng (gồm cả yêu cầu"
                                                + " chưa duyệt). Đây không phải tỷ lệ trên đơn đã bán."),
                                evidence(
                                        "fit-applied",
                                        "Lượt áp dụng / mở Fit Finder",
                                        (""
                                                + ""
                                                + jsString(field(fit, "applied"))
                                                + " / "
                                                + jsString(field(fit, "opened"))
                                                + " lượt"),
                                        "Sự kiện Fit Finder trong kỳ",
                                        "Đếm sự kiện áp dụng size và mở công cụ; chưa ghép theo người dùng hoặc phiên,"
                                                + " không coi là tỷ lệ chuyển đổi.")),
                        "reasoning",
                        (truthy(field(feedback, "total"))
                                ? (""
                                        + "Trong "
                                        + jsString(field(feedback, "total"))
                                        + " phản hồi tự nguyện, có "
                                        + jsString(mismatch)
                                        + " phản hồi không vừa ("
                                        + jsString(
                                                percent(
                                                        (num(mismatch)
                                                                / num(field(feedback, "total")))))
                                        + "). "
                                        + jsString(
                                                (truthy(mismatch)
                                                        ? "Đây là tín hiệu để kiểm tra số đo thực tế và hướng dẫn chọn size ở"
                                                                + " các dòng hàng bị phản ánh."
                                                        : "Mẫu hiện tại chưa ghi nhận phản hồi chật hoặc rộng, cần tiếp tục"
                                                                + " theo dõi khi có thêm đơn."))
                                        + "")
                                : (""
                                        + "Chưa có phản hồi sau giao hàng. "
                                        + jsString(field(fit, "opened"))
                                        + " lượt mở công cụ và "
                                        + jsString(field(fit, "sizeReturnCount"))
                                        + " yêu cầu trả do size chưa đủ để kết luận cần tăng hoặc giảm kích thước bảng"
                                        + " size.")),
                        "actions",
                        (truthy((truthy(mismatch) ? mismatch : field(fit, "sizeReturnCount")))
                                ? List.of(
                                        "Đối chiếu các phản hồi và yêu cầu trả theo sản phẩm, biến thể, lý do cụ thể.",
                                        "Đo lại sản phẩm được phản ánh; bổ sung số đo và mô tả độ ôm/rộng trước khi sửa"
                                                + " hướng dẫn chọn size.")
                                : List.of(
                                        "Mời khách đã nhận hàng phản hồi đúng size, chật hoặc rộng.",
                                        "Bổ sung số đo thực tế cho các biến thể còn thiếu và tiếp tục theo dõi phản"
                                                + " hồi.")),
                        "limitation",
                        "Phản hồi tự nguyện có thể thiên lệch; lượt dùng công cụ không chứng minh Fit Finder"
                                + " làm giảm trả hàng. Chưa đủ dữ liệu để kết luận một size cụ thể bị lỗi.",
                        "followUp",
                        "Theo dõi số phản hồi lệch size trên tổng phản hồi và lý do trả hàng sau khi cập"
                                + " nhật.");
        Object top = item(field(dashboard, "topProducts"), 0);
        Object promotion =
                m(
                        "id",
                        "promotion",
                        "category",
                        "Khuyến mãi & bán hàng",
                        "priority",
                        "medium",
                        "status",
                        "insufficient",
                        "title",
                        (truthy(top)
                                ? "Chọn sản phẩm thử nghiệm từ doanh số đã thu"
                                : "Tạo đường cơ sở trước khi chạy khuyến mãi"),
                        "evidence",
                        List.of(
                                evidence(
                                        "best-seller",
                                        "Sản phẩm dẫn đầu doanh thu",
                                        (truthy(top)
                                                ? field(top, "name")
                                                : "Chưa có sản phẩm đã bán"),
                                        "Dòng hàng trong đơn đã thanh toán",
                                        (truthy(top)
                                                ? (""
                                                        + ""
                                                        + jsString(field(top, "quantity"))
                                                        + " sản phẩm, "
                                                        + jsString(field(top, "orderCount"))
                                                        + " đơn, "
                                                        + jsString(
                                                                money(
                                                                        field(
                                                                                top,
                                                                                "collectedRevenue")))
                                                        + " doanh thu dòng hàng; chưa trừ hoàn tiền từng phần.")
                                                : "Loại đơn chưa thanh toán khỏi danh sách bán chạy.")),
                                evidence(
                                        "pending-revenue",
                                        "Giá trị đơn chờ thanh toán",
                                        money(field(s, "projectedRevenue")),
                                        "Đơn hàng trong kỳ",
                                        "Tổng giá trị đơn COD chưa thu, chờ chuyển khoản hoặc chờ xác minh; loại đơn đã"
                                                + " hủy/hết hạn. Không phải dự báo doanh thu."),
                                evidence(
                                        "campaign-data",
                                        "Dữ liệu hiệu quả chiến dịch",
                                        "Chưa được thu thập",
                                        "Phạm vi dữ liệu hiện có",
                                        "Chưa có mã chiến dịch gắn với đơn, chi phí quảng cáo hoặc nhóm đối chứng để đo"
                                                + " hiệu quả khuyến mãi.")),
                        "reasoning",
                        (truthy(top)
                                ? (""
                                        + "“"
                                        + jsString(field(top, "name"))
                                        + "” dẫn đầu doanh thu dòng hàng đã thanh toán trong kỳ nên có thể được cân"
                                        + " nhắc cho thử nghiệm trưng bày hoặc bán kèm. Doanh số này không chứng minh"
                                        + " khách nhạy giá hay chương trình khuyến mãi có hiệu quả.")
                                : "Chưa có doanh số đã thu theo sản phẩm để chọn mặt hàng thử nghiệm. Tổng đơn và"
                                        + " lượt xem riêng lẻ không cho biết khuyến mãi có tạo thêm doanh thu hay"
                                        + " không."),
                        "actions",
                        List.of(
                                "Gắn mã chiến dịch với đơn hàng và ghi nhận mức giảm giá, chi phí quảng cáo.",
                                (truthy(top)
                                        ? "Thử một thay đổi nhỏ với sản phẩm dẫn đầu; so sánh số đơn và lãi gộp với"
                                                + " nhóm đối chứng cùng thời gian trước khi mở rộng."
                                        : "Thu thập đơn đã thanh toán và giá vốn để thiết lập số liệu trước chiến"
                                                + " dịch.")),
                        "limitation",
                        "Chưa thể tính hiệu quả đầu tư hoặc đề xuất một mức giảm giá cụ thể. Sản phẩm bán chạy"
                                + " chưa chắc là sản phẩm lãi cao nhất.",
                        "followUp",
                        "So sánh lãi gộp sau chi phí chiến dịch và số đơn đã thanh toán giữa nhóm thử và nhóm"
                                + " đối chứng.");
        List<Map<String, Object>> sections =
                new ArrayList<>(List.of(obj(price), obj(size), obj(promotion)));
        sections.sort(Comparator.comparingInt(v -> "high".equals(v.get("priority")) ? 0 : 1));
        return m(
                "version",
                2,
                "range",
                field(dashboard, "range"),
                "shop",
                field(dashboard, "shop"),
                "source",
                "rules",
                "dataQuality",
                field(dashboard, "dataQuality"),
                "headline",
                (truthy(field(s, "totalOrders"))
                        ? "Ưu tiên hành động từ dữ liệu của shop"
                        : "Bắt đầu từ việc hoàn thiện dữ liệu"),
                "summary",
                (""
                        + "Phân tích "
                        + jsString(field(s, "totalOrders"))
                        + " đơn hàng, "
                        + jsString(field(feedback, "total"))
                        + " phản hồi size và "
                        + jsString(field(fit, "totalReturns"))
                        + " yêu cầu trả hàng trong kỳ. Mỗi nhận định đi kèm nguồn số liệu và giới hạn kết"
                        + " luận."),
                "sections",
                sections);
    }

    public static Map<String, Object> rank(Map<String, Object> report, Object input) {
        var sections = docs(report.get("sections"));
        var ids = sections.stream().map(v -> v.get("id")).toList();
        var ranking = arr(input);
        if (ranking.size() != ids.size()
                || new HashSet<>(ranking).size() != ids.size()
                || !ranking.stream().allMatch(ids::contains)) return report;
        var out = copy(report);
        out.put("source", "ai_ranked");
        out.put(
                "sections",
                ranking.stream()
                        .map(
                                id ->
                                        sections.stream()
                                                .filter(s -> Objects.equals(s.get("id"), id))
                                                .findFirst()
                                                .orElseThrow())
                        .toList());
        return out;
    }
}
