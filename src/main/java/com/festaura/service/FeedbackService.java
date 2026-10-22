package com.festaura.service;

import com.festaura.dao.FeedbackDAO;
import com.festaura.model.User;
import com.itextpdf.kernel.colors.DeviceRgb;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfWriter;
import com.itextpdf.layout.Document;
import com.itextpdf.layout.element.Cell;
import com.itextpdf.layout.element.Paragraph;
import com.itextpdf.layout.element.Table;
import com.itextpdf.layout.properties.UnitValue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Feature 17: collect ratings, analyse them, and produce the post-fest summary PDF. */
public class FeedbackService {

    public static final int MAX_COMMENT_LENGTH = 1000;
    private static final int KEYWORD_LIMIT = 12;
    private static final int LIST_SIZE = 3;
    /** Events need this many ratings before they can be called most praised / criticised. */
    private static final int MIN_RESPONSES = 3;

    private static final Set<String> STOP_WORDS = Set.of(
            "the", "and", "was", "were", "for", "are", "this", "that", "with", "very", "but", "not", "had", "has",
            "have", "you", "our", "they", "their", "from", "all", "can", "will", "too", "its", "it's", "just", "got",
            "out", "one", "more", "than", "also", "some", "there", "what", "when", "which", "would", "could", "about",
            "been", "being", "into", "your", "who", "how", "much", "many", "really", "event", "fest");

    public record Keyword(String word, int count) {
    }

    public record Analytics(List<FeedbackDAO.EventRating> byEvent, List<FeedbackDAO.EventRating> mostPraised,
                            List<FeedbackDAO.EventRating> mostCriticised, List<Keyword> keywords,
                            int totalResponses, double overallAverage) {
    }

    private final FeedbackDAO dao;
    private final Path outputDir;

    public FeedbackService() {
        this(new FeedbackDAO(), Paths.get(System.getProperty("user.home"), ".festaura", "reports"));
    }

    public FeedbackService(FeedbackDAO dao, Path outputDir) {
        this.dao = dao;
        this.outputDir = outputDir;
    }

    public List<FeedbackDAO.Reviewable> reviewable(User me) {
        return dao.reviewableFor(me.getUserId());
    }

    public void submit(User me, int eventId, int rating, String comment) {
        if (rating < 1 || rating > 5) throw new ValidationException("Pick a rating from 1 to 5 stars.");
        String text = comment == null ? "" : comment.trim();
        if (text.length() > MAX_COMMENT_LENGTH) {
            throw new ValidationException("Comment is too long (max " + MAX_COMMENT_LENGTH + " characters).");
        }
        if (!dao.canReview(eventId, me.getUserId())) {
            throw new ValidationException("You can only review events you registered for, once they have started, and only once.");
        }
        dao.insert(eventId, me.getUserId(), rating, text.isEmpty() ? null : text);
    }

    public Analytics analytics() {
        return analyse(dao.ratingsPerEvent(), dao.comments());
    }

    /** Pure analysis step, unit-tested directly. */
    public static Analytics analyse(List<FeedbackDAO.EventRating> ratings, List<FeedbackDAO.Comment> comments) {
        List<FeedbackDAO.EventRating> sorted = ratings.stream()
                .sorted(Comparator.comparingDouble(FeedbackDAO.EventRating::average).reversed()
                        .thenComparing(FeedbackDAO.EventRating::event)).toList();
        List<FeedbackDAO.EventRating> qualified = sorted.stream().filter(r -> r.responses() >= MIN_RESPONSES).toList();
        List<FeedbackDAO.EventRating> praised = qualified.stream().limit(LIST_SIZE).toList();
        List<FeedbackDAO.EventRating> criticised = qualified.stream()
                .sorted(Comparator.comparingDouble(FeedbackDAO.EventRating::average).thenComparing(FeedbackDAO.EventRating::event))
                .limit(LIST_SIZE).toList();
        int total = ratings.stream().mapToInt(FeedbackDAO.EventRating::responses).sum();
        double overall = total == 0 ? 0 : ratings.stream().mapToDouble(r -> r.average() * r.responses()).sum() / total;
        return new Analytics(sorted, praised, criticised,
                keywords(comments.stream().map(FeedbackDAO.Comment::text).toList(), KEYWORD_LIMIT), total, overall);
    }

    /** Most frequent meaningful words (3+ letters, stop words removed), most frequent first. */
    public static List<Keyword> keywords(List<String> comments, int limit) {
        Map<String, Integer> counts = new HashMap<>();
        for (String c : comments) {
            if (c == null) continue;
            for (String w : c.toLowerCase(Locale.ROOT).split("[^a-z']+")) {
                if (w.length() >= 3 && !STOP_WORDS.contains(w)) counts.merge(w, 1, Integer::sum);
            }
        }
        return counts.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .limit(limit).map(e -> new Keyword(e.getKey(), e.getValue())).toList();
    }

    /** Writes the post-fest summary report and returns the file. */
    public Path generateReport() {
        byte[] pdf = renderReport(analytics());
        try {
            Files.createDirectories(outputDir);
            Path file = outputDir.resolve("post-fest-summary.pdf");
            Files.write(file, pdf);
            return file;
        } catch (IOException e) {
            throw new IllegalStateException("Could not save the report: " + e.getMessage(), e);
        }
    }

    public static byte[] renderReport(Analytics a) {
        DeviceRgb purple = new DeviceRgb(0x4C, 0x1D, 0x95);
        DeviceRgb muted = new DeviceRgb(0x6B, 0x64, 0x80);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PdfDocument pdf = new PdfDocument(new PdfWriter(out)); Document doc = new Document(pdf)) {
            doc.add(new Paragraph("FestAura - Post-Fest Feedback Summary").setFontSize(22).setBold().setFontColor(purple));
            doc.add(new Paragraph(a.totalResponses() + " responses across " + a.byEvent().size() + " events, overall average "
                    + String.format(Locale.ROOT, "%.2f", a.overallAverage()) + " / 5").setFontColor(muted));

            doc.add(heading("Most praised"));
            doc.add(simpleList(a.mostPraised()));
            doc.add(heading("Needs attention"));
            doc.add(simpleList(a.mostCriticised()));

            doc.add(heading("What people talked about"));
            doc.add(new Paragraph(a.keywords().isEmpty() ? "No comments yet."
                    : String.join(", ", a.keywords().stream().map(k -> k.word() + " (" + k.count() + ")").toList()))
                    .setFontSize(10));

            doc.add(heading("All events"));
            Table table = new Table(UnitValue.createPercentArray(new float[]{60, 20, 20})).useAllAvailableWidth();
            for (String h : new String[]{"Event", "Responses", "Average"}) {
                table.addHeaderCell(new Cell().add(new Paragraph(h).setBold().setFontSize(10)));
            }
            for (FeedbackDAO.EventRating r : a.byEvent()) {
                table.addCell(new Cell().add(new Paragraph(r.event()).setFontSize(10)));
                table.addCell(new Cell().add(new Paragraph(String.valueOf(r.responses())).setFontSize(10)));
                table.addCell(new Cell().add(new Paragraph(String.format(Locale.ROOT, "%.2f", r.average())).setFontSize(10)));
            }
            doc.add(table);
        }
        return out.toByteArray();
    }

    private static Paragraph heading(String text) {
        return new Paragraph(text).setFontSize(14).setBold().setMarginTop(14).setMarginBottom(4);
    }

    private static Paragraph simpleList(List<FeedbackDAO.EventRating> rows) {
        if (rows.isEmpty()) return new Paragraph("Not enough ratings yet (an event needs " + MIN_RESPONSES + ").").setFontSize(10);
        StringBuilder sb = new StringBuilder();
        for (FeedbackDAO.EventRating r : rows) {
            sb.append(r.event()).append(" - ").append(String.format(Locale.ROOT, "%.2f", r.average()))
                    .append(" (").append(r.responses()).append(" ratings)\n");
        }
        return new Paragraph(sb.toString().trim()).setFontSize(10);
    }
}
