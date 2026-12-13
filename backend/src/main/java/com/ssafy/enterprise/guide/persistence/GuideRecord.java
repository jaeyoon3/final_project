package com.ssafy.enterprise.guide.persistence;

import java.time.LocalDateTime;

/** MyBatis properties are mapped explicitly to the four snake_case DB columns. */
public class GuideRecord {

    private Long guideId;
    private Long applicationId;
    private String resultJson;
    private LocalDateTime createdAt;

    public GuideRecord() {
    }

    public GuideRecord(Long applicationId, String resultJson, LocalDateTime createdAt) {
        this.applicationId = applicationId;
        this.resultJson = resultJson;
        this.createdAt = createdAt;
    }

    public Long getGuideId() { return guideId; }
    public void setGuideId(Long guideId) { this.guideId = guideId; }
    public Long getApplicationId() { return applicationId; }
    public void setApplicationId(Long applicationId) { this.applicationId = applicationId; }
    public String getResultJson() { return resultJson; }
    public void setResultJson(String resultJson) { this.resultJson = resultJson; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
}
