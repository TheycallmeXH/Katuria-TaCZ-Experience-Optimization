package com.katuria.taczopt.animation.door;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DoorBlockClassifierTest {

    @Test
    void classifiesVanillaDoorsTrapdoorsAndFenceGatesCorrectly() {
        DoorBlockClassifier.BlockDescriptor oakDoor = new DoorBlockClassifier.BlockDescriptor(
                true, false, false, true, "minecraft", "oak_door", "net.minecraft.world.level.block.DoorBlock");
        DoorBlockClassifier.BlockDescriptor ironDoor = new DoorBlockClassifier.BlockDescriptor(
                true, false, false, false, "minecraft", "iron_door", "net.minecraft.world.level.block.DoorBlock");
        DoorBlockClassifier.BlockDescriptor oakTrapdoor = new DoorBlockClassifier.BlockDescriptor(
                false, true, false, true, "minecraft", "oak_trapdoor", "net.minecraft.world.level.block.TrapDoorBlock");
        DoorBlockClassifier.BlockDescriptor ironTrapdoor = new DoorBlockClassifier.BlockDescriptor(
                false, true, false, false, "minecraft", "iron_trapdoor", "net.minecraft.world.level.block.TrapDoorBlock");
        DoorBlockClassifier.BlockDescriptor oakGate = new DoorBlockClassifier.BlockDescriptor(
                false, false, true, true, "minecraft", "oak_fence_gate", "net.minecraft.world.level.block.FenceGateBlock");

        assertEquals(DoorBlockClassifier.DoorKind.DOOR,
                DoorBlockClassifier.classifyDescriptor(oakDoor, DoorBlockClassifier.Options.DEFAULT));
        assertEquals(DoorBlockClassifier.DoorKind.NONE,
                DoorBlockClassifier.classifyDescriptor(ironDoor, DoorBlockClassifier.Options.DEFAULT));
        assertEquals(DoorBlockClassifier.DoorKind.TRAPDOOR,
                DoorBlockClassifier.classifyDescriptor(oakTrapdoor, DoorBlockClassifier.Options.DEFAULT));
        assertEquals(DoorBlockClassifier.DoorKind.NONE,
                DoorBlockClassifier.classifyDescriptor(ironTrapdoor, DoorBlockClassifier.Options.DEFAULT));
        assertEquals(DoorBlockClassifier.DoorKind.FENCE_GATE,
                DoorBlockClassifier.classifyDescriptor(oakGate, DoorBlockClassifier.Options.DEFAULT));
    }

    @Test
    void blocksProtectedModdedDoorsAndSupportsDoomsdayDecoration() {
        DoorBlockClassifier.BlockDescriptor securityCraftKeypad = new DoorBlockClassifier.BlockDescriptor(
                true, false, false, true, "securitycraft", "keypad_door",
                "net.geforcemods.securitycraft.blocks.KeypadDoorBlock");
        DoorBlockClassifier.BlockDescriptor securityCraftReinforced = new DoorBlockClassifier.BlockDescriptor(
                true, false, false, true, "securitycraft", "reinforced_door",
                "net.geforcemods.securitycraft.blocks.reinforced.ReinforcedDoorBlock");
        DoorBlockClassifier.BlockDescriptor bunkerAirlock = new DoorBlockClassifier.BlockDescriptor(
                true, false, false, false, "bunker_down", "airlock_iron_door",
                "com.bunkerdown.block.AirlockIronDoorBlock");
        DoorBlockClassifier.BlockDescriptor doomsdayDoor = new DoorBlockClassifier.BlockDescriptor(
                true, false, false, false, "doomsday_decoration", "metal_door",
                "com.doomsday.block.DoomsdayDoorBlock");

        assertEquals(DoorBlockClassifier.DoorKind.NONE,
                DoorBlockClassifier.classifyDescriptor(securityCraftKeypad, DoorBlockClassifier.Options.DEFAULT));
        assertEquals(DoorBlockClassifier.DoorKind.NONE,
                DoorBlockClassifier.classifyDescriptor(securityCraftReinforced, DoorBlockClassifier.Options.DEFAULT));
        assertEquals(DoorBlockClassifier.DoorKind.NONE,
                DoorBlockClassifier.classifyDescriptor(bunkerAirlock, DoorBlockClassifier.Options.DEFAULT));
        assertEquals(DoorBlockClassifier.DoorKind.DOOR,
                DoorBlockClassifier.classifyDescriptor(doomsdayDoor, DoorBlockClassifier.Options.DEFAULT));

        DoorBlockClassifier.Options noDoomsday = new DoorBlockClassifier.Options(true, true, true, false);
        assertEquals(DoorBlockClassifier.DoorKind.NONE,
                DoorBlockClassifier.classifyDescriptor(doomsdayDoor, noDoomsday));
    }

    @Test
    void respectsIndividualBlockCategoryToggles() {
        DoorBlockClassifier.BlockDescriptor oakDoor = new DoorBlockClassifier.BlockDescriptor(
                true, false, false, true, "minecraft", "oak_door", "net.minecraft.world.level.block.DoorBlock");
        DoorBlockClassifier.BlockDescriptor oakTrapdoor = new DoorBlockClassifier.BlockDescriptor(
                false, true, false, true, "minecraft", "oak_trapdoor", "net.minecraft.world.level.block.TrapDoorBlock");
        DoorBlockClassifier.BlockDescriptor oakGate = new DoorBlockClassifier.BlockDescriptor(
                false, false, true, true, "minecraft", "oak_fence_gate", "net.minecraft.world.level.block.FenceGateBlock");

        DoorBlockClassifier.Options doorsOnly = new DoorBlockClassifier.Options(true, false, false, true);
        assertEquals(DoorBlockClassifier.DoorKind.DOOR, DoorBlockClassifier.classifyDescriptor(oakDoor, doorsOnly));
        assertEquals(DoorBlockClassifier.DoorKind.NONE, DoorBlockClassifier.classifyDescriptor(oakTrapdoor, doorsOnly));
        assertEquals(DoorBlockClassifier.DoorKind.NONE, DoorBlockClassifier.classifyDescriptor(oakGate, doorsOnly));
    }

    @Test
    void reachCheckMeasuresDistanceToNearestPointOnBlockCube() {
        // Player standing right next to block (10, 64, 10)
        assertTrue(DoorBlockClassifier.isWithinReach(12.5, 65.6, 10.5, 10, 64, 10, 4.5));
        // Just inside 5.0 block reach from block face x=11.0
        assertTrue(DoorBlockClassifier.isWithinReach(15.9, 64.5, 10.5, 10, 64, 10, 5.0));
        // Outside 5.0 block reach
        assertFalse(DoorBlockClassifier.isWithinReach(16.2, 64.5, 10.5, 10, 64, 10, 5.0));
        // Invalid maxReach
        assertFalse(DoorBlockClassifier.isWithinReach(10.5, 64.5, 10.5, 10, 64, 10, 0.0));
    }

    @Test
    void classifiesContainersAndSwitchesAndRespectsTogglesAndSecurityExclusions() {
        DoorBlockClassifier.BlockDescriptor chest = new DoorBlockClassifier.BlockDescriptor(
                false, false, false, true, "minecraft", "chest",
                "net.minecraft.world.level.block.ChestBlock", true, false);
        DoorBlockClassifier.BlockDescriptor button = new DoorBlockClassifier.BlockDescriptor(
                false, false, false, true, "minecraft", "stone_button",
                "net.minecraft.world.level.block.ButtonBlock", false, true);
        DoorBlockClassifier.BlockDescriptor securityChest = new DoorBlockClassifier.BlockDescriptor(
                false, false, false, true, "securitycraft", "keypad_chest",
                "net.geforcemods.securitycraft.blocks.KeypadChestBlock", true, false);

        assertEquals(DoorBlockClassifier.DoorKind.CONTAINER,
                DoorBlockClassifier.classifyDescriptor(chest, DoorBlockClassifier.Options.DEFAULT));
        assertEquals(DoorBlockClassifier.DoorKind.SWITCH,
                DoorBlockClassifier.classifyDescriptor(button, DoorBlockClassifier.Options.DEFAULT));
        assertEquals(DoorBlockClassifier.DoorKind.NONE,
                DoorBlockClassifier.classifyDescriptor(securityChest, DoorBlockClassifier.Options.DEFAULT));

        DoorBlockClassifier.Options noContainersOrSwitches =
                new DoorBlockClassifier.Options(true, true, true, true, false, false);
        assertEquals(DoorBlockClassifier.DoorKind.NONE,
                DoorBlockClassifier.classifyDescriptor(chest, noContainersOrSwitches));
        assertEquals(DoorBlockClassifier.DoorKind.NONE,
                DoorBlockClassifier.classifyDescriptor(button, noContainersOrSwitches));
    }
}
