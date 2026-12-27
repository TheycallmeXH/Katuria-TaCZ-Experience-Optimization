package com.katuria.taczopt.animation.brake;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.katuria.taczopt.animation.brake.RunBrakeNetwork.RunBrakeRequestPacket;
import com.katuria.taczopt.animation.brake.RunBrakeNetwork.RunBrakeSyncPacket;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

class RunBrakePacketTest {
    @Test
    void fastRunAddsAnOptionalFlagAfterTheLegacyFields() {
        var buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (boolean parcool : new boolean[]{false, true}) {
                var request = new RunBrakeRequestPacket(1, parcool);
                RunBrakeRequestPacket.encode(request, buf);
                assertEquals(parcool ? 2 : 1, buf.readableBytes());
                assertEquals(request, RunBrakeRequestPacket.decode(buf));
                var sync = new RunBrakeSyncPacket(256, 1, parcool);
                RunBrakeSyncPacket.encode(sync, buf);
                assertEquals(parcool ? 4 : 3, buf.readableBytes());
                assertEquals(sync, RunBrakeSyncPacket.decode(buf));
                assertFalse(buf.isReadable());
            }
        } finally {
            buf.release();
        }
    }
}
