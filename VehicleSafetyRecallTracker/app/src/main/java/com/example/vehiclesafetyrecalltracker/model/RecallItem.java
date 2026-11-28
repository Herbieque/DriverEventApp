package com.example.vehiclesafetyrecalltracker.model;

import com.example.vehiclesafetyrecalltracker.db.RecallEntity;

/**
 * Data model representing a vehicle recall item in the UI layer.
 * Used by both live NHTSA API search results and saved Room database records.
 */
public class RecallItem {

    private int id; // Room DB primary key (0 if not yet saved in DB)
    private String make;
    private String model;
    private String modelYear;
    private String campaignNumber;
    private String component;
    private String summary;
    private String consequence;
    private String remedy;
    private boolean isSaved;

    /** Parameterized constructor for RecallItem. */
    public RecallItem(String make, String model, String modelYear, String campaignNumber,
                      String component, String summary, String consequence, String remedy, boolean isSaved) {
        this.make = make;
        this.model = model;
        this.modelYear = modelYear;
        this.campaignNumber = campaignNumber;
        this.component = component;
        this.summary = summary;
        this.consequence = consequence;
        this.remedy = remedy;
        this.isSaved = isSaved;
    }

    /** Factory method converting a Room RecallEntity to a UI RecallItem. */
    public static RecallItem fromEntity(RecallEntity entity) {
        RecallItem item = new RecallItem(
                entity.getMake(),
                entity.getModel(),
                entity.getModelYear(),
                entity.getCampaignNumber(),
                entity.getComponent(),
                entity.getSummary(),
                entity.getConsequence(),
                entity.getRemedy(),
                true
        );
        item.setId(entity.getId());
        return item;
    }

    /** Converts this RecallItem object into a Room RecallEntity for database insertion. */
    public RecallEntity toEntity() {
        RecallEntity entity = new RecallEntity(
                make, model, modelYear, campaignNumber, component, summary, consequence, remedy
        );
        if (id > 0) {
            entity.setId(id);
        }
        return entity;
    }

    // Getters and Setters
    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public String getMake() {
        return make;
    }

    public String getModel() {
        return model;
    }

    public String getModelYear() {
        return modelYear;
    }

    public String getCampaignNumber() {
        return campaignNumber;
    }

    public String getComponent() {
        return component;
    }

    public String getSummary() {
        return summary;
    }

    public String getConsequence() {
        return consequence;
    }

    public String getRemedy() {
        return remedy;
    }

    public boolean isSaved() {
        return isSaved;
    }

    public void setSaved(boolean saved) {
        isSaved = saved;
    }
}
