package com.miroir.domain.catalog.model;

import java.time.Instant;
import java.util.List;

public record ReviewSummary(
        String productId,
        long count,
        double average,
        boolean trueToSize,
        List<String> commonFeedback,
        Instant updatedAt) {
    public record Signal(double rating, String comment, String fit) {}

    public ReviewSummary {
        commonFeedback = List.copyOf(commonFeedback);
    }

    public static ReviewSummary calculate(String product, List<Signal> reviews, Instant at) {
        long count = reviews.size();
        double average =
                Math.round(reviews.stream().mapToDouble(Signal::rating).sum() / count * 100d)
                        / 100d;
        var comments =
                reviews.stream()
                        .map(Signal::comment)
                        .map(String::trim)
                        .filter(c -> !c.isEmpty())
                        .toList();
        boolean fit =
                reviews.stream().filter(r -> "true_to_size".equals(r.fit())).count()
                        >= Math.max(1, (long) Math.ceil(count / 2d));
        return new ReviewSummary(
                product,
                count,
                average,
                fit,
                comments.subList(Math.max(0, comments.size() - 8), comments.size()),
                at);
    }

    public String text() {
        String averageText =
                average == (long) average
                        ? String.valueOf((long) average)
                        : String.valueOf(average);
        return count + " user reviews, average " + averageText + "/5.";
    }
}
