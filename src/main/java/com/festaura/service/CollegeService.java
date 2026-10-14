package com.festaura.service;

import com.festaura.dao.CollegeDAO;
import com.festaura.model.College;

import java.util.List;

public class CollegeService {

    private final CollegeDAO collegeDAO;

    public CollegeService() {
        this(new CollegeDAO());
    }

    public CollegeService(CollegeDAO collegeDAO) {
        this.collegeDAO = collegeDAO;
    }

    public College register(String name, String city, String affiliation, String contact, String maxPerEvent) {
        String n = trim(name);
        if (n.isEmpty()) throw new ValidationException("College name is required.");
        if (n.length() > 150) throw new ValidationException("College name is too long.");
        College college = new College(n, trim(city), trim(affiliation), trim(contact), parseLimit(maxPerEvent));
        return collegeDAO.insert(college);
    }

    public List<College> findAll() {
        return collegeDAO.findAll();
    }

    public College findById(int collegeId) {
        return collegeDAO.findById(collegeId);
    }

    /** Blank means no limit (0); otherwise a non-negative whole number. */
    public static int parseLimit(String text) {
        String t = trim(text);
        if (t.isEmpty()) return 0;
        try {
            int value = Integer.parseInt(t);
            if (value < 0) throw new ValidationException("Max participants cannot be negative.");
            return value;
        } catch (NumberFormatException e) {
            throw new ValidationException("Max participants must be a whole number.");
        }
    }

    private static String trim(String s) {
        return s == null ? "" : s.trim();
    }
}
