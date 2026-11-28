package com.example.vehiclesafetyrecalltracker;

import com.example.vehiclesafetyrecalltracker.db.RecallEntity;
import com.example.vehiclesafetyrecalltracker.model.RecallItem;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * Unit test suite verifying data transformation between RecallItem UI models and Room RecallEntity objects.
 */
public class RecallItemUnitTest {

    /**
     * Tests bidrectional conversion between RecallItem and RecallEntity.
     */
    @Test
    public void testRecallItemEntityConversion() {
        // Create initial UI model instance
        RecallItem item = new RecallItem(
                "Honda", "Accord", "2018", "20V314000",
                "FUEL PUMP", "Fuel pump may fail.",
                "Engine stall while driving.", "Replace fuel pump assembly.", false
        );

        // Convert UI model to Room Entity
        RecallEntity entity = item.toEntity();
        assertEquals("Honda", entity.getMake());
        assertEquals("Accord", entity.getModel());
        assertEquals("2018", entity.getModelYear());
        assertEquals("20V314000", entity.getCampaignNumber());
        assertEquals("FUEL PUMP", entity.getComponent());
        assertEquals("Fuel pump may fail.", entity.getSummary());
        assertEquals("Engine stall while driving.", entity.getConsequence());
        assertEquals("Replace fuel pump assembly.", entity.getRemedy());

        // Simulate database ID assignment and convert back to UI model
        entity.setId(42);
        RecallItem converted = RecallItem.fromEntity(entity);

        assertEquals(42, converted.getId());
        assertEquals("Honda", converted.getMake());
        assertEquals("Accord", converted.getModel());
        assertEquals("2018", converted.getModelYear());
        assertEquals("20V314000", converted.getCampaignNumber());
        assertTrue(converted.isSaved());
    }
}
