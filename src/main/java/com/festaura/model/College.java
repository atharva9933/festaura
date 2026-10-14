package com.festaura.model;

import java.time.LocalDateTime;

public class College {

    private int collegeId;
    private String collegeName;
    private String city;
    private String affiliation;
    private String coordinatorContact;
    private String logoPath;
    private int maxParticipantsPerEvent;
    private LocalDateTime createdAt;

    public College() {
    }

    public College(String collegeName, String city, String affiliation,
                    String coordinatorContact, int maxParticipantsPerEvent) {
        this.collegeName = collegeName;
        this.city = city;
        this.affiliation = affiliation;
        this.coordinatorContact = coordinatorContact;
        this.maxParticipantsPerEvent = maxParticipantsPerEvent;
    }

    public int getCollegeId() {
        return collegeId;
    }

    public void setCollegeId(int collegeId) {
        this.collegeId = collegeId;
    }

    public String getCollegeName() {
        return collegeName;
    }

    public void setCollegeName(String collegeName) {
        this.collegeName = collegeName;
    }

    public String getCity() {
        return city;
    }

    public void setCity(String city) {
        this.city = city;
    }

    public String getAffiliation() {
        return affiliation;
    }

    public void setAffiliation(String affiliation) {
        this.affiliation = affiliation;
    }

    public String getCoordinatorContact() {
        return coordinatorContact;
    }

    public void setCoordinatorContact(String coordinatorContact) {
        this.coordinatorContact = coordinatorContact;
    }

    public String getLogoPath() {
        return logoPath;
    }

    public void setLogoPath(String logoPath) {
        this.logoPath = logoPath;
    }

    public int getMaxParticipantsPerEvent() {
        return maxParticipantsPerEvent;
    }

    public void setMaxParticipantsPerEvent(int maxParticipantsPerEvent) {
        this.maxParticipantsPerEvent = maxParticipantsPerEvent;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    @Override
    public String toString() {
        return collegeName + " (" + city + ")";
    }
}
