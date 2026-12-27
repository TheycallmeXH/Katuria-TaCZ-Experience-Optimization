package org.mods.gd656peek.mixin;

import java.util.List;
import java.util.Set;
import net.minecraftforge.fml.loading.FMLLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

public final class Gd656peekMixinPlugin implements IMixinConfigPlugin {
    private static final String TACZ_PREFIX = "org.mods.gd656peek.mixin.tacz.";
    private static final String TACZ_ADDITIONS_PREFIX = "org.mods.gd656peek.mixin.taczadditions.";
    private static final String TACZ_ADVANCED_PREFIX = "org.mods.gd656peek.mixin.taczadvanced.";
    private static final String FIRSTBODY_PREFIX = "org.mods.gd656peek.mixin.firstbody.";

    public void onLoad(String mixinPackage) {
    }

    public String getRefMapperConfig() {
        return null;
    }

    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.startsWith(TACZ_PREFIX)) {
            return isModLoaded("tacz");
        }
        if (mixinClassName.startsWith(TACZ_ADDITIONS_PREFIX)) {
            return isModLoaded("taczadditions");
        }
        if (mixinClassName.startsWith(TACZ_ADVANCED_PREFIX)) {
            return isModLoaded("taczadvanced");
        }
        if (mixinClassName.startsWith(FIRSTBODY_PREFIX)) {
            return isModLoaded("firstbody");
        }
        return true;
    }

    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    public List<String> getMixins() {
        return null;
    }

    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    private static boolean isModLoaded(String modId) {
        try {
            return FMLLoader.getLoadingModList().getModFileById(modId) != null;
        } catch (Exception var2) {
            return false;
        }
    }
}
