package com.katuria.taczopt.muzzle;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.tacz.guns.client.model.FunctionalBedrockPart;
import com.tacz.guns.client.model.bedrock.BedrockPart;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class MuzzleGeometryTest {
    @Test
    void nestedBarrelsAreSubmittedOnce() throws IOException {
        for (String id : List.of("db_long", "db_short", "glock_17", "hk_mp5a5", "m1014", "rpk")) {
            var targets = MuzzlePartLocator.scanGunModelForBuiltInMuzzle(read("gun/" + id));
            assertEquals(1, targets.size(), id);
            assertEquals(3, MuzzlePartLocator.classifyBuiltInPartTier(targets.get(0).targetPart().name), id);
        }
    }

    @Test
    void dedicatedMuzzleStillOverridesContainingBarrel() throws IOException {
        for (String id : List.of("m249", "m107", "m4a1", "hk416d")) {
            var targets = MuzzlePartLocator.scanGunModelForBuiltInMuzzle(read("gun/" + id));
            assertEquals(1, targets.size(), id);
            assertEquals("muzzle_default", targets.get(0).targetPart().name, id);
            assertFalse(targets.get(0).ancestorPath().isEmpty());
        }
        var targets = MuzzlePartLocator.scanGunModelForBuiltInMuzzle(read("gun/type_81"));
        assertEquals(1, targets.size());
        assertEquals("flashhider", targets.get(0).targetPart().name);
    }

    @Test
    void attachmentGeometryIsAcceptedButFlashLocatorAloneIsInsufficient() throws IOException {
        List<BedrockPart> suppressor = read("attachment/muzzle_silencer_socom_rc1");
        assertTrue(suppressor.stream().anyMatch(part -> MuzzlePartLocator.hasRenderableGeometry(part, true)));
        assertTrue(MuzzlePartLocator.scanGunModelForBuiltInMuzzle(read("gun/kar98")).isEmpty());
    }

    @Test
    void onlyDirectAdapterChildrenCanBeSelected() {
        var container = new BedrockPart("attachment_adapter");
        var module = new BedrockPart("jail_break");
        var nested = new BedrockPart("gun");
        nested.cubes.add(null);
        module.addChild(nested);
        container.addChild(module);
        assertSame(module, MuzzlePartLocator.scanAdapter(container, "jail_break").targetPart());
        assertNull(MuzzlePartLocator.scanAdapter(container, "gun"));
        assertNull(MuzzlePartLocator.scanAdapter(null, "gun"));
    }

    @Test
    void misleadingWrapperOrMalformedTreeIsSkipped() {
        var root = new BedrockPart("root");
        var misleading = new BedrockPart("barrel");
        var gun = new BedrockPart("body");
        gun.cubes.add(null);
        root.addChild(misleading);
        misleading.addChild(gun);
        assertTrue(MuzzlePartLocator.scanGunModelForBuiltInMuzzle(List.of(root)).isEmpty());
        root.cubes.add(null);
        assertFalse(MuzzlePartLocator.scanGunModelForBuiltInMuzzle(List.of(root)).isEmpty());
        gun.addChild(root);
        assertTrue(MuzzlePartLocator.scanGunModelForBuiltInMuzzle(List.of(root)).isEmpty());
    }

    // Use the active TaCZ jar's actual bone names and hierarchy, without constructing GL resources.
    private static List<BedrockPart> read(String model) throws IOException {
        String path = "/assets/tacz/custom/tacz_default_gun/assets/tacz/geo_models/" + model + "_geo.json";
        List<BedrockPart> roots = new ArrayList<>();
        Map<String, BedrockPart> parts = new HashMap<>();
        try (var stream = BedrockPart.class.getResourceAsStream(path)) {
            assertNotNull(stream, path);
            var bones = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8))
                    .getAsJsonObject().getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject()
                    .getAsJsonArray("bones");
            for (JsonElement entry : bones) {
                var bone = entry.getAsJsonObject();
                String id = bone.get("name").getAsString();
                BedrockPart node = parts.computeIfAbsent(id, name -> new FunctionalBedrockPart(null, name));
                if (bone.has("cubes")) bone.getAsJsonArray("cubes").forEach(cube -> node.cubes.add(null));
                if (bone.has("parent")) {
                    parts.computeIfAbsent(bone.get("parent").getAsString(),
                            name -> new FunctionalBedrockPart(null, name)).addChild(node);
                } else {
                    roots.add(node);
                }
            }
        }
        return roots;
    }
}
