package org.mods.gd656peek.network;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;
import org.mods.gd656peek.ServerConfig;
import org.mods.gd656peek.network.PeekNetworking.ServerConfigPacket;

import static org.junit.jupiter.api.Assertions.*;

class PeekConfigPacketTest {
    @Test
    void weightIsAnOptionalTrailerAndOldServersUseUnweightedLean() {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var defaults = ServerConfig.Snapshot.defaults();
            new ServerConfigPacket(defaults).encode(buf);
            int originalSize = buf.writerIndex() - Float.BYTES;
            assertEquals(1F, buf.getFloat(originalSize));
            buf.setFloat(originalSize, 1.75F);
            var synced = ServerConfigPacket.decode(buf).snapshot();
            assertEquals(1.75F, synced.peekWeightStrength);
            assertFalse(buf.isReadable());
            buf.setIndex(0, originalSize);
            var legacy = ServerConfigPacket.decode(buf).snapshot();
            assertEquals(0F, legacy.peekWeightStrength);
            assertEquals(defaults.peekDurationSeconds, legacy.peekDurationSeconds);
            assertEquals(defaults.cornerBraceYawRecoilMultiplier, legacy.cornerBraceYawRecoilMultiplier);
            assertFalse(buf.isReadable());
        } finally {
            buf.release();
        }
    }
}
