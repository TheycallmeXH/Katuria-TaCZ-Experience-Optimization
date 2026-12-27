package com.katuria.taczopt.animation.door;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.reflect.Field;
import java.util.Locale;
import java.util.Set;

/**
 * Classifies blocks eligible for the door-interaction hand reach animation.
 * <p>
 * Improves on Tacz-Animation-Additions' {@code DoorCompat} (which only accepted vanilla non-iron
 * {@link DoorBlock} and {@code doomsday_decoration:*}) by supporting hand-openable doors, trapdoors,
 * and fence gates across vanilla and modded blocks while strictly excluding protected/locked/redstone-only
 * doors (e.g., vanilla iron doors/trapdoors, SecurityCraft keypad/scanner/reinforced doors, and
 * non-hand-openable airlock doors).
 */
public final class DoorBlockClassifier {
    public static final String DOOMSDAY_DECORATION_NAMESPACE = "doomsday_decoration";

    private static final Set<String> EXCLUDED_NAMESPACES = Set.of(
            "securitycraft"
    );

    private static final Set<String> EXCLUDED_CLASS_FRAGMENTS = Set.of(
            "securitycraft",
            "keypaddoor",
            "scannerdoor",
            "reinforceddoor",
            "specialdoor",
            "airlockirondoor"
    );

    private static volatile boolean trapDoorTypeFieldResolved = false;
    private static Field trapDoorTypeField = null;

    private DoorBlockClassifier() {
    }

    public enum DoorKind {
        NONE,
        DOOR,
        TRAPDOOR,
        FENCE_GATE;

        public static DoorKind fromOrdinal(int ordinal) {
            DoorKind[] values = values();
            if (ordinal < 0 || ordinal >= values.length) {
                return NONE;
            }
            return values[ordinal];
        }
    }

    public record Options(
            boolean animateDoors,
            boolean animateTrapdoors,
            boolean animateFenceGates,
            boolean allowDoomsdayDecorationDoors
    ) {
        public static final Options DEFAULT = new Options(true, true, true, true);
    }

    /**
     * Pure metadata snapshot of a block, enabling deterministic JUnit 5 tests without Minecraft registries.
     */
    public record BlockDescriptor(
            boolean isDoorBlock,
            boolean isTrapDoorBlock,
            boolean isFenceGateBlock,
            boolean canOpenByHand,
            String namespace,
            String path,
            String blockClassName
    ) {
    }

    public static DoorKind classify(BlockState state) {
        return classify(state, DoorAnimationConfig.createClassifierOptions());
    }

    public static DoorKind classify(BlockState state, Options options) {
        if (state == null || options == null) {
            return DoorKind.NONE;
        }
        Block block = state.getBlock();
        boolean isDoor = block instanceof DoorBlock;
        boolean isTrapDoor = block instanceof TrapDoorBlock;
        boolean isFenceGate = block instanceof FenceGateBlock;
        if (!isDoor && !isTrapDoor && !isFenceGate) {
            return DoorKind.NONE;
        }

        boolean canOpenByHand;
        if (block instanceof DoorBlock door) {
            canOpenByHand = door.type().canOpenByHand();
        } else if (block instanceof TrapDoorBlock trapDoor) {
            canOpenByHand = canTrapDoorOpenByHand(state, trapDoor);
        } else {
            canOpenByHand = true;
        }

        ResourceLocation key = ForgeRegistries.BLOCKS.getKey(block);
        String namespace = key != null ? key.getNamespace() : "";
        String path = key != null ? key.getPath() : "";
        String className = block.getClass().getName();

        return classifyDescriptor(
                new BlockDescriptor(isDoor, isTrapDoor, isFenceGate, canOpenByHand, namespace, path, className),
                options
        );
    }

    public static DoorKind classifyDescriptor(BlockDescriptor desc, Options options) {
        if (desc == null || options == null) {
            return DoorKind.NONE;
        }
        String ns = normalize(desc.namespace());
        String path = normalize(desc.path());
        String cls = normalize(desc.blockClassName());

        if (isProtectedOrLockedDoor(ns, path, cls)) {
            return DoorKind.NONE;
        }

        if (desc.isDoorBlock()) {
            if (!options.animateDoors()) {
                return DoorKind.NONE;
            }
            if (isExplicitlyNonHandDoor(ns, path)) {
                return DoorKind.NONE;
            }
            if (desc.canOpenByHand()) {
                return DoorKind.DOOR;
            }
            if (options.allowDoomsdayDecorationDoors() && DOOMSDAY_DECORATION_NAMESPACE.equals(ns)) {
                return DoorKind.DOOR;
            }
            return DoorKind.NONE;
        }

        if (desc.isTrapDoorBlock()) {
            if (!options.animateTrapdoors()) {
                return DoorKind.NONE;
            }
            if (isExplicitlyNonHandDoor(ns, path)) {
                return DoorKind.NONE;
            }
            return desc.canOpenByHand() ? DoorKind.TRAPDOOR : DoorKind.NONE;
        }

        if (desc.isFenceGateBlock()) {
            if (!options.animateFenceGates()) {
                return DoorKind.NONE;
            }
            return desc.canOpenByHand() ? DoorKind.FENCE_GATE : DoorKind.NONE;
        }

        return DoorKind.NONE;
    }

    /**
     * Checks 3D distance from a point (typically player eye position) to the nearest point on a
     * block's unit cube {@code [blockX, blockX + 1] x [blockY, blockY + 1] x [blockZ, blockZ + 1]}.
     */
    public static boolean isWithinReach(
            double originX,
            double originY,
            double originZ,
            int blockX,
            int blockY,
            int blockZ,
            double maxReach
    ) {
        if (maxReach <= 0.0D || !Double.isFinite(maxReach)) {
            return false;
        }
        double clampedX = clamp(originX, blockX, blockX + 1.0D);
        double clampedY = clamp(originY, blockY, blockY + 1.0D);
        double clampedZ = clamp(originZ, blockZ, blockZ + 1.0D);
        double dx = originX - clampedX;
        double dy = originY - clampedY;
        double dz = originZ - clampedZ;
        return (dx * dx + dy * dy + dz * dz) <= (maxReach * maxReach);
    }

    private static boolean canTrapDoorOpenByHand(BlockState state, TrapDoorBlock trapDoor) {
        if (state.is(BlockTags.WOODEN_TRAPDOORS)) {
            return true;
        }
        Field field = resolveTrapDoorTypeField();
        if (field != null) {
            try {
                Object value = field.get(trapDoor);
                if (value instanceof BlockSetType setType) {
                    return setType.canOpenByHand();
                }
            } catch (IllegalAccessException ignored) {
            }
        }
        return false;
    }

    private static Field resolveTrapDoorTypeField() {
        if (!trapDoorTypeFieldResolved) {
            trapDoorTypeFieldResolved = true;
            for (Field f : TrapDoorBlock.class.getDeclaredFields()) {
                if (f.getType() == BlockSetType.class) {
                    try {
                        f.setAccessible(true);
                        trapDoorTypeField = f;
                    } catch (RuntimeException ignored) {
                    }
                    break;
                }
            }
        }
        return trapDoorTypeField;
    }

    private static boolean isProtectedOrLockedDoor(String ns, String path, String className) {
        if (EXCLUDED_NAMESPACES.contains(ns)) {
            return true;
        }
        for (String fragment : EXCLUDED_CLASS_FRAGMENTS) {
            if (className.contains(fragment)) {
                return true;
            }
        }
        return path.contains("reinforced") || path.contains("keypad") || path.contains("scanner");
    }

    private static boolean isExplicitlyNonHandDoor(String ns, String path) {
        return "minecraft".equals(ns) && ("iron_door".equals(path) || "iron_trapdoor".equals(path));
    }

    private static String normalize(String raw) {
        return raw == null ? "" : raw.toLowerCase(Locale.ROOT);
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
