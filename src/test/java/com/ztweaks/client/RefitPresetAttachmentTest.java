package com.ztweaks.client;

import com.tacz.guns.api.item.attachment.AttachmentType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RefitPresetAttachmentTest {
    @Test
    void invalidIdNeverReachesAttachmentIndex() {
        for (String raw : new String[]{null, "", " ", "not a valid ID"}) {
            assertNull(Tacz120Compat.presetAttachment(raw, AttachmentType.STOCK,
                    ignored -> fail("invalid id queried")));
        }
    }

    @Test
    void missingOrChangedPackEntryCannotBeInstalledInTheWrongSlot() {
        String id = "ccrp:m14_bipod";
        assertNull(Tacz120Compat.presetAttachment(id, AttachmentType.STOCK, ignored -> null));
        assertNull(Tacz120Compat.presetAttachment(id, AttachmentType.STOCK, ignored -> AttachmentType.GRIP));
        assertEquals(id, Tacz120Compat.presetAttachment(id, AttachmentType.STOCK,
                ignored -> AttachmentType.STOCK).toString());
    }
}
