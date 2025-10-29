
import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagLayout;
import java.awt.GridBagConstraints;
import java.awt.Insets;
import java.io.File;
import java.io.FileWriter;
import java.io.PrintWriter;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.*; // Using util collections for brevity

public class Main {

    // ---------------------- Simple data models (unchanged logic) ----------------------

    /** Represents a half-open window [start, end). */
    static class TimeSlot implements Comparable<TimeSlot> {
        LocalDateTime start, end;

        TimeSlot(LocalDateTime s, LocalDateTime e) {
            if (!e.isAfter(s)) {
                throw new IllegalArgumentException("End must be after Start.");
            }
            start = s;
            end = e;
        }

        /** True when two windows overlap in time. */
        boolean overlaps(TimeSlot other) {
            return !(end.isEqual(other.start) || end.isBefore(other.start)
                  || start.isEqual(other.end) || start.isAfter(other.end));
        }

        /** Intersection of two windows, or null if none. */
        TimeSlot intersect(TimeSlot other) {
            LocalDateTime s = start.isAfter(other.start) ? start : other.start;
            LocalDateTime e = end.isBefore(other.end) ? end   : other.end;
            return e.isAfter(s) ? new TimeSlot(s, e) : null;
        }

        @Override public int compareTo(TimeSlot o) { return start.compareTo(o.start); }
        @Override public String toString() { return start + " → " + end; }
    }

    /** Minimal profile (name/email + availability list). */
    static class Profile {
        String name;
        String email;
        java.util.List<TimeSlot> availability = new ArrayList<>();

        Profile(String name, String email) {
            this.name = name;
            this.email = email;
        }
        @Override public String toString() { return name + " <" + email + ">"; }
    }

    /** One scheduled interview record. */
    static class Interview {
        enum Status { PLANNED, CONFIRMED, COMPLETED, CANCELED }

        final String id;
        final Profile candidate;
        final Profile interviewer;
        TimeSlot slot;
        Status status = Status.PLANNED;
        String location = "Video: https://meet.example.com/abc";

        Interview(String id, Profile c, Profile i, TimeSlot s) {
            this.id = id;
            this.candidate = c;
            this.interviewer = i;
            this.slot = s;
        }

        @Override public String toString() {
            return "Interview[" + id + "] " + candidate.name + " ↔ " + interviewer.name +
                   " @ [" + slot.start + " — " + slot.end + "] " + status;
        }
    }

    // ------------------------------ Utilities (same behavior) ------------------------------

    // Required input format
    static final DateTimeFormatter ISO_MIN = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");

    /** Light cleanup for common typos/spaces. */
    static String tidy(String s) {
        if (s == null) return "";
        s = s.trim();
        s = s.replace(';', ':');  // 11;00 -> 11:00
        s = s.replace("T ", "T"); // remove stray space after T
        s = s.replace(" ", "");   // remove any spaces
        return s;
    }

    /** Parse with user-friendly error dialog. */
    static LocalDateTime parseLDTOrExplain(String raw, java.awt.Component parent) {
        String s = tidy(raw);
        try {
            return LocalDateTime.parse(s, ISO_MIN);
        } catch (DateTimeParseException ex) {
            JOptionPane.showMessageDialog(
                parent,
                "Invalid date-time: \"" + raw + "\"\nUse: yyyy-MM-ddTHH:mm (e.g., 2025-10-30T11:00)",
                "Invalid Date-Time",
                JOptionPane.ERROR_MESSAGE
            );
            throw ex;
        }
    }

    /** Find the earliest 60-minute overlap between two availability lists. */
    static TimeSlot earliest60(java.util.List<TimeSlot> a, java.util.List<TimeSlot> b) {
        java.util.List<TimeSlot> a2 = new ArrayList<>(a);
        java.util.List<TimeSlot> b2 = new ArrayList<>(b);
        Collections.sort(a2);
        Collections.sort(b2);

        Duration need = Duration.ofMinutes(60);
        for (TimeSlot x : a2) {
            for (TimeSlot y : b2) {
                TimeSlot ov = x.intersect(y);
                if (ov == null) continue;
                LocalDateTime start = ov.start;
                LocalDateTime end   = start.plus(need);
                if (!end.isAfter(ov.end)) {
                    return new TimeSlot(start, end);
                }
            }
        }
        return null;
    }

    /** Basic conflict: same candidate or interviewer must not overlap. */
    static boolean conflicts(Interview cand, java.util.List<Interview> existing) {
        for (Interview iv : existing) {
            if (iv.status == Interview.Status.CANCELED) continue;
            boolean sameInterviewer = iv.interviewer.email.equalsIgnoreCase(cand.interviewer.email);
            boolean sameCandidate   = iv.candidate.email.equalsIgnoreCase(cand.candidate.email);
            boolean overlap         = iv.slot.overlaps(cand.slot);
            if (overlap && (sameInterviewer || sameCandidate)) return true;
        }
        return false;
    }

    /** Export a tiny .ics file to import into calendar apps. */
    static File exportICS(Interview iv) throws Exception {
        File dir = new File("calendars");
        if (!dir.exists()) dir.mkdirs();
        File out = new File(dir, "Interview_" + iv.id + ".ics");

        DateTimeFormatter iCal = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss");
        try (PrintWriter pw = new PrintWriter(new FileWriter(out))) {
            pw.println("BEGIN:VCALENDAR");
            pw.println("VERSION:2.0");
            pw.println("PRODID:-//Multi Interview Scheduler//EN");
            pw.println("BEGIN:VEVENT");
            pw.println("UID:" + iv.id);
            pw.println("DTSTART:" + iv.slot.start.format(iCal));
            pw.println("DTEND:"   + iv.slot.end.format(iCal));
            pw.println("SUMMARY:Interview - " + iv.candidate.name + " with " + iv.interviewer.name);
            pw.println("DESCRIPTION:" + iv.toString().replace('\n', ' '));
            pw.println("LOCATION:" + iv.location);
            pw.println("END:VEVENT");
            pw.println("END:VCALENDAR");
        }
        return out;
    }

    // --------------------------------- GUI (same screens/text) ---------------------------------

    public static void main(String[] args) {
        SwingUtilities.invokeLater(Main::buildAndShowUI);
    }

    private static void buildAndShowUI() {
        // Main frame
        JFrame f = new JFrame("Interview Scheduler — Multiple Candidates & Interviewers (Single File)");
        f.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        f.setSize(1100, 680);
        f.setLocationRelativeTo(null);

        // ---------- Top: profile inputs ----------
        JPanel top = new JPanel(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6,6,6,6);
        gbc.fill = GridBagConstraints.HORIZONTAL;

        JTextField tfCandName  = new JTextField(14);
        JTextField tfCandEmail = new JTextField(18);
        JButton    btnAddCandProfile = new JButton("Add/Update Candidate");

        JTextField tfIntrName  = new JTextField(14);
        JTextField tfIntrEmail = new JTextField(18);
        JButton    btnAddIntrProfile = new JButton("Add/Update Interviewer");

        int r = 0;
        gbc.gridx=0; gbc.gridy=r; top.add(new JLabel("Candidate Name"), gbc);
        gbc.gridx=1; top.add(tfCandName, gbc);
        gbc.gridx=2; top.add(new JLabel("Candidate Email"), gbc);
        gbc.gridx=3; top.add(tfCandEmail, gbc);
        gbc.gridx=4; top.add(btnAddCandProfile, gbc);

        r++;
        gbc.gridx=0; gbc.gridy=r; top.add(new JLabel("Interviewer Name"), gbc);
        gbc.gridx=1; top.add(tfIntrName, gbc);
        gbc.gridx=2; top.add(new JLabel("Interviewer Email"), gbc);
        gbc.gridx=3; top.add(tfIntrEmail, gbc);
        gbc.gridx=4; top.add(btnAddIntrProfile, gbc);

        // ---------- Middle: profiles + availability lists ----------
        DefaultComboBoxModel<Profile> modelCandProfiles = new DefaultComboBoxModel<>();
        DefaultComboBoxModel<Profile> modelIntrProfiles = new DefaultComboBoxModel<>();
        JComboBox<Profile> cbCandProfiles = new JComboBox<>(modelCandProfiles);
        JComboBox<Profile> cbIntrProfiles = new JComboBox<>(modelIntrProfiles);

        DefaultListModel<String> modelCandSlots = new DefaultListModel<>();
        DefaultListModel<String> modelIntrSlots = new DefaultListModel<>();
        JList<String> listCandSlots = new JList<>(modelCandSlots);
        JList<String> listIntrSlots = new JList<>(modelIntrSlots);

        JButton btnAddCandSlot  = new JButton("Add Candidate Slot");
        JButton btnDelCandSlot  = new JButton("Remove Selected");
        JButton btnClrCandSlots = new JButton("Clear All");

        JButton btnAddIntrSlot  = new JButton("Add Interviewer Slot");
        JButton btnDelIntrSlot  = new JButton("Remove Selected");
        JButton btnClrIntrSlots = new JButton("Clear All");

        JPanel mid = new JPanel(new GridBagLayout());
        GridBagConstraints m = new GridBagConstraints();
        m.insets = new Insets(6,6,6,6);
        m.fill = GridBagConstraints.BOTH;
        m.weightx = 1; m.weighty = 1;

        int rr = 0;
        m.gridx=0; m.gridy=rr; mid.add(new JLabel("Candidate Profiles"), m);
        m.gridx=1;              mid.add(new JLabel("Interviewer Profiles"), m);

        rr++;
        m.gridx=0; m.gridy=rr; mid.add(cbCandProfiles, m);
        m.gridx=1;              mid.add(cbIntrProfiles, m);

        rr++;
        m.gridx=0; m.gridy=rr; mid.add(new JScrollPane(listCandSlots), m);
        m.gridx=1;              mid.add(new JScrollPane(listIntrSlots), m);

        rr++;
        JPanel candBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        candBtns.add(btnAddCandSlot); candBtns.add(btnDelCandSlot); candBtns.add(btnClrCandSlots);
        m.gridx=0; m.gridy=rr; m.weighty=0; mid.add(candBtns, m);

        JPanel intrBtns = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        intrBtns.add(btnAddIntrSlot); intrBtns.add(btnDelIntrSlot); intrBtns.add(btnClrIntrSlots);
        m.gridx=1; m.gridy=rr; mid.add(intrBtns, m);

        // ---------- Bottom: schedule table + actions ----------
        String[] cols = {"ID","Candidate","Interviewer","Start","End","Status"};
        DefaultTableModel tableModel = new DefaultTableModel(cols, 0) {
            @Override public boolean isCellEditable(int r2,int c){ return false; }
        };
        JTable tbl = new JTable(tableModel);

        JButton btnSchedule = new JButton("Auto-Schedule 60 min");
        JButton btnStatus   = new JButton("Change Status…");
        JButton btnExport   = new JButton("Export .ics");

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        actions.add(btnSchedule);
        actions.add(btnStatus);
        actions.add(btnExport);

        // Layout containers (unchanged)
        f.getContentPane().setLayout(new BorderLayout());
        f.add(top, BorderLayout.NORTH);

        JPanel center = new JPanel(new BorderLayout());
        center.add(mid, BorderLayout.CENTER);
        center.add(actions, BorderLayout.SOUTH);
        f.add(center, BorderLayout.CENTER);

        f.add(new JScrollPane(tbl), BorderLayout.SOUTH);

        // ---------- In-memory stores ----------
        Map<String, Profile> candidates   = new LinkedHashMap<>(); // key: email
        Map<String, Profile> interviewers = new LinkedHashMap<>(); // key: email
        java.util.List<Interview> interviews = new ArrayList<>();

        // Helpers to refresh availability displays
        Runnable refreshCandSlots = () -> {
            modelCandSlots.clear();
            Profile p = (Profile) cbCandProfiles.getSelectedItem();
            if (p == null) return;
            Collections.sort(p.availability);
            for (TimeSlot t : p.availability) modelCandSlots.addElement(t.toString());
        };
        Runnable refreshIntrSlots = () -> {
            modelIntrSlots.clear();
            Profile p = (Profile) cbIntrProfiles.getSelectedItem();
            if (p == null) return;
            Collections.sort(p.availability);
            for (TimeSlot t : p.availability) modelIntrSlots.addElement(t.toString());
        };

        // ---------- Add/Update profiles ----------
        btnAddCandProfile.addActionListener(e -> {
            String name = tfCandName.getText().trim();
            String email = tfCandEmail.getText().trim();
            if (name.isEmpty() || email.isEmpty()) {
                JOptionPane.showMessageDialog(f, "Enter Candidate Name & Email.", "Missing", JOptionPane.WARNING_MESSAGE);
                return;
            }
            Profile p = candidates.get(email.toLowerCase());
            if (p == null) {
                p = new Profile(name, email);
                candidates.put(email.toLowerCase(), p);
                modelCandProfiles.addElement(p);
                cbCandProfiles.setSelectedItem(p);
            } else {
                p.name = name; // update displayed name
                cbCandProfiles.repaint();
            }
            JOptionPane.showMessageDialog(f, "Candidate saved.");
        });

        btnAddIntrProfile.addActionListener(e -> {
            String name = tfIntrName.getText().trim();
            String email = tfIntrEmail.getText().trim();
            if (name.isEmpty() || email.isEmpty()) {
                JOptionPane.showMessageDialog(f, "Enter Interviewer Name & Email.", "Missing", JOptionPane.WARNING_MESSAGE);
                return;
            }
            Profile p = interviewers.get(email.toLowerCase());
            if (p == null) {
                p = new Profile(name, email);
                interviewers.put(email.toLowerCase(), p);
                modelIntrProfiles.addElement(p);
                cbIntrProfiles.setSelectedItem(p);
            } else {
                p.name = name;
                cbIntrProfiles.repaint();
            }
            JOptionPane.showMessageDialog(f, "Interviewer saved.");
        });

        // Update list views when selection changes
        cbCandProfiles.addActionListener(e -> refreshCandSlots.run());
        cbIntrProfiles.addActionListener(e -> refreshIntrSlots.run());

        // ---------- Availability editing (same prompts/labels) ----------
        btnAddCandSlot.addActionListener(e -> {
            Profile p = (Profile) cbCandProfiles.getSelectedItem();
            if (p == null) {
                JOptionPane.showMessageDialog(f, "Select a Candidate profile first.");
                return;
            }
            String s  = JOptionPane.showInputDialog(f, "Start (yyyy-MM-ddTHH:mm):", "2025-10-30T11:00"); if (s  == null) return;
            String e1 = JOptionPane.showInputDialog(f, "End   (yyyy-MM-ddTHH:mm):", "2025-10-30T12:00"); if (e1 == null) return;
            try {
                TimeSlot ts = new TimeSlot(parseLDTOrExplain(s, f), parseLDTOrExplain(e1, f));
                p.availability.add(ts);
                refreshCandSlots.run();
            } catch (Exception ignore) { /* user already saw message */ }
        });

        btnAddIntrSlot.addActionListener(e -> {
            Profile p = (Profile) cbIntrProfiles.getSelectedItem();
            if (p == null) {
                JOptionPane.showMessageDialog(f, "Select an Interviewer profile first.");
                return;
            }
            String s  = JOptionPane.showInputDialog(f, "Start (yyyy-MM-ddTHH:mm):", "2025-10-30T11:00"); if (s  == null) return;
            String e1 = JOptionPane.showInputDialog(f, "End   (yyyy-MM-ddTHH:mm):", "2025-10-30T12:00"); if (e1 == null) return;
            try {
                TimeSlot ts = new TimeSlot(parseLDTOrExplain(s, f), parseLDTOrExplain(e1, f));
                p.availability.add(ts);
                refreshIntrSlots.run();
            } catch (Exception ignore) { }
        });

        btnDelCandSlot.addActionListener(e -> {
            Profile p = (Profile) cbCandProfiles.getSelectedItem();
            int idx = listCandSlots.getSelectedIndex();
            if (p != null && idx >= 0 && idx < p.availability.size()) {
                p.availability.remove(idx);
                refreshCandSlots.run();
            }
        });

        btnDelIntrSlot.addActionListener(e -> {
            Profile p = (Profile) cbIntrProfiles.getSelectedItem();
            int idx = listIntrSlots.getSelectedIndex();
            if (p != null && idx >= 0 && idx < p.availability.size()) {
                p.availability.remove(idx);
                refreshIntrSlots.run();
            }
        });

        btnClrCandSlots.addActionListener(e -> {
            Profile p = (Profile) cbCandProfiles.getSelectedItem();
            if (p != null) {
                p.availability.clear();
                refreshCandSlots.run();
            }
        });

        btnClrIntrSlots.addActionListener(e -> {
            Profile p = (Profile) cbIntrProfiles.getSelectedItem();
            if (p != null) {
                p.availability.clear();
                refreshIntrSlots.run();
            }
        });

        // ---------- Scheduling & table actions (strings unchanged) ----------
        btnSchedule.addActionListener(e -> {
            Profile c = (Profile) cbCandProfiles.getSelectedItem();
            Profile i = (Profile) cbIntrProfiles.getSelectedItem();
            if (c == null || i == null) {
                JOptionPane.showMessageDialog(f, "Select both a Candidate and an Interviewer profile.", "Missing", JOptionPane.WARNING_MESSAGE);
                return;
            }
            if (c.availability.isEmpty() || i.availability.isEmpty()) {
                JOptionPane.showMessageDialog(f, "Add availability slots for both profiles.", "No Availability", JOptionPane.WARNING_MESSAGE);
                return;
            }
            TimeSlot s = earliest60(c.availability, i.availability);
            if (s == null) {
                JOptionPane.showMessageDialog(f, "No common 60-minute overlap found.", "No Match", JOptionPane.INFORMATION_MESSAGE);
                return;
            }
            Interview iv = new Interview(UUID.randomUUID().toString().substring(0,8), c, i, s);
            if (conflicts(iv, interviews)) {
                JOptionPane.showMessageDialog(f, "Conflict with an existing interview for the same person.", "Conflict", JOptionPane.ERROR_MESSAGE);
                return;
            }
            interviews.add(iv);
            tableModel.addRow(new Object[]{iv.id, iv.candidate.name, iv.interviewer.name, iv.slot.start, iv.slot.end, iv.status});
            JOptionPane.showMessageDialog(f, "Scheduled:\n" + iv + "\n\n(Email notifications simulated)");
        });

        btnStatus.addActionListener(e -> {
            int rowIdx = tbl.getSelectedRow();
            if (rowIdx < 0 || rowIdx >= interviews.size()) return;
            Interview iv = interviews.get(rowIdx);
            Interview.Status pick = (Interview.Status) JOptionPane.showInputDialog(
                    f, "Select new status", "Change Status",
                    JOptionPane.PLAIN_MESSAGE, null, Interview.Status.values(), iv.status);
            if (pick != null) {
                iv.status = pick;
                tableModel.setValueAt(pick, rowIdx, 5);
                JOptionPane.showMessageDialog(f, "Status updated to " + pick);
            }
        });

        btnExport.addActionListener(e -> {
            int rowIdx = tbl.getSelectedRow();
            if (rowIdx < 0 || rowIdx >= interviews.size()) return;
            Interview iv = interviews.get(rowIdx);
            try {
                File file = exportICS(iv);
                JOptionPane.showMessageDialog(f, "Saved: " + file.getAbsolutePath());
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(f, "Export failed: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
            }
        });

        // Show window
        f.setVisible(true);
    }
}
