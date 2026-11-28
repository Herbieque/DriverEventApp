package com.example.vehiclesafetyrecalltracker.db;

import androidx.room.Entity;
import androidx.room.Index;
import androidx.room.PrimaryKey;

/**
 * Room Entity representing a vehicle recall saved in the local SQLite database.
 * 
 * Requirement 4:
 * Defines table schema 'recalls' and specifies a unique composite index on
 * (campaignNumber, make, model, modelYear) to enforce duplicate prevention at the database level.
 */
@Entity(
    tableName = "recalls",
    indices = {@Index(value = {"campaignNumber", "make", "model", "modelYear"}, unique = true)}
)
public class RecallEntity {

    // Primary key with autoincrement integer ID
    @PrimaryKey(autoGenerate = true)
    private int id;

    // Vehicle details
    private String make;
    private String model;
    private String modelYear;

    // Recall payload fields
    private String campaignNumber;
    private String component;
    private String summary;
    private String consequence;
    private String remedy;

    /** Default no-arg constructor required by Room ORM. */
    public RecallEntity() {
    }

    /** Parameterized constructor for creating entity instances. */
    public RecallEntity(String make, String model, String modelYear, String campaignNumber,
                        String component, String summary, String consequence, String remedy) {
        this.make = make;
        this.model = model;
        this.modelYear = modelYear;
        this.campaignNumber = campaignNumber;
        this.component = component;
        this.summary = summary;
        this.consequence = consequence;
        this.remedy = remedy;
    }

    // Getters and Setters for Room ORM field access
    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public String getMake() {
        return make;
    }

    public void setMake(String make) {
        this.make = make;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public String getModelYear() {
        return modelYear;
    }

    public void setModelYear(String modelYear) {
        this.modelYear = modelYear;
    }

    public String getCampaignNumber() {
        return campaignNumber;
    }

    public void setCampaignNumber(String campaignNumber) {
        this.campaignNumber = campaignNumber;
    }

    public String getComponent() {
        return component;
    }

    public void setComponent(String component) {
        this.component = component;
    }

    public String getSummary() {
        return summary;
    }

    public void setSummary(String summary) {
        this.summary = summary;
    }

    public String getConsequence() {
        return consequence;
    }

    public void setConsequence(String consequence) {
        this.consequence = consequence;
    }

    public String getRemedy() {
        return remedy;
    }

    public void setRemedy(String remedy) {
        this.remedy = remedy;
    }
}
