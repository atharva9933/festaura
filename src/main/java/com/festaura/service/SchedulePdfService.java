package com.festaura.service;

import com.festaura.dao.FestDAO;
import com.festaura.dao.RegistrationDAO;
import com.festaura.model.Event;
import com.festaura.model.EventStatus;
import com.festaura.model.Fest;
import com.festaura.model.Registration;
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
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** The published schedule as a printable PDF, grouped by day. */
public class SchedulePdfService {

    private static final DeviceRgb PURPLE = new DeviceRgb(0x4C, 0x1D, 0x95);
    private static final DeviceRgb MUTED = new DeviceRgb(0x6B, 0x64, 0x80);

    private final EventService eventService;
    private final FestDAO festDAO;
    private final Path outputDir;
    private final RegistrationDAO registrationDAO;

    public SchedulePdfService() {
        this(new EventService(), new FestDAO(), Paths.get(System.getProperty("user.home"), ".festaura", "schedules"));
    }

    public SchedulePdfService(EventService eventService, FestDAO festDAO, Path outputDir) {
        this(eventService, festDAO, outputDir, new RegistrationDAO());
    }

    public SchedulePdfService(EventService eventService, FestDAO festDAO, Path outputDir, RegistrationDAO registrationDAO) {
        this.eventService = eventService;
        this.festDAO = festDAO;
        this.outputDir = outputDir;
        this.registrationDAO = registrationDAO;
    }

    /** Personal schedule: only the events this participant is registered for. */
    public Path generateFor(User participant) {
        Set<Integer> mine = registrationDAO.findByUser(participant.getUserId()).stream()
                .filter(Registration::isActive).map(Registration::getEventId).collect(Collectors.toSet());
        List<Fest> fests = festDAO.findAll();
        String festName = fests.isEmpty() ? "FestAura" : fests.get(0).getFestName();
        byte[] pdf = render(festName + " - " + participant.getFullName(),
                eventService.catalog().stream().filter(e -> mine.contains(e.getEventId())).toList());
        return write("schedule-" + participant.getUserId() + ".pdf", pdf);
    }

    private Path write(String filename, byte[] pdf) {
        try {
            Files.createDirectories(outputDir);
            Path file = outputDir.resolve(filename);
            Files.write(file, pdf);
            return file;
        } catch (IOException e) {
            throw new IllegalStateException("Could not save the schedule: " + e.getMessage(), e);
        }
    }

    /** Writes schedule.pdf for the events visible to participants and returns the file. */
    public Path generate() {
        List<Fest> fests = festDAO.findAll();
        String festName = fests.isEmpty() ? "FestAura" : fests.get(0).getFestName();
        return write("schedule.pdf", render(festName, eventService.catalog()));
    }

    /** Only scheduled, non-draft events are listed; unscheduled ones are mentioned in a footnote count. */
    public static byte[] render(String festName, List<Event> events) {
        Map<LocalDate, List<Event>> byDay = new TreeMap<>();
        int unscheduled = 0;
        for (Event e : events) {
            if (e.getStatus() == EventStatus.DRAFT) continue;
            if (e.getSlotDate() == null) {
                unscheduled++;
                continue;
            }
            byDay.computeIfAbsent(e.getSlotDate(), d -> new java.util.ArrayList<>()).add(e);
        }

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (PdfDocument pdf = new PdfDocument(new PdfWriter(out)); Document doc = new Document(pdf)) {
            doc.add(new Paragraph(festName + " - Schedule").setFontSize(22).setBold().setFontColor(PURPLE));
            if (byDay.isEmpty()) {
                doc.add(new Paragraph("No events have been scheduled yet.").setFontColor(MUTED));
            }
            for (var day : byDay.entrySet()) {
                doc.add(new Paragraph(day.getKey().format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy")))
                        .setFontSize(14).setBold().setMarginTop(14).setMarginBottom(4));
                Table table = new Table(UnitValue.createPercentArray(new float[]{18, 34, 20, 28})).useAllAvailableWidth();
                for (String h : new String[]{"Time", "Event", "Category", "Venue"}) {
                    table.addHeaderCell(new Cell().add(new Paragraph(h).setBold().setFontSize(10)));
                }
                day.getValue().sort(Comparator.comparing(Event::getStartTime,
                        Comparator.nullsLast(Comparator.naturalOrder())).thenComparing(Event::getName));
                for (Event e : day.getValue()) {
                    String time = e.getStartTime() == null ? "-"
                            : e.getStartTime() + (e.getEndTime() == null ? "" : " - " + e.getEndTime());
                    table.addCell(cell(time));
                    table.addCell(cell(e.getName()));
                    table.addCell(cell(e.getCategoryName()));
                    table.addCell(cell(e.getVenueName()));
                }
                doc.add(table);
            }
            if (unscheduled > 0) {
                doc.add(new Paragraph(unscheduled + " more event(s) have no date yet.").setFontSize(9)
                        .setFontColor(MUTED).setMarginTop(12));
            }
        }
        return out.toByteArray();
    }

    private static Cell cell(String text) {
        return new Cell().add(new Paragraph(text == null ? "" : text).setFontSize(10));
    }
}
