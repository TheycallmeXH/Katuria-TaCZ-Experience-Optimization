package com.katuria.taczopt.mixin.compat;

import java.util.List;
import java.util.Set;
import net.minecraftforge.fml.loading.FMLLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Guards optional third-party compatibility mixins so they only apply when the corresponding
 * target mod (such as {@code tacz_first_to_third}) is actually installed.
 */
public final class KteoCompatMixinPlugin implements IMixinConfigPlugin {
    private static final String FTT_PREFIX = "com.katuria.taczopt.mixin.compat.ftt.";
    private static final String FTT_GUN_TUCK_MIXIN = "com.katuria.taczopt.mixin.compat.ftt.FttGunTuckCompatMixin";
    private static final String HANDYCAM_PREFIX = "com.katuria.taczopt.mixin.compat.handycam.";
    private static final String PARCOOL_PREFIX = "com.katuria.taczopt.mixin.compat.parcool.";

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (FTT_GUN_TUCK_MIXIN.equals(mixinClassName)) {
            return isModLoaded("tacz_first_to_third") && isModLoaded("taczadditions");
        }
        if (mixinClassName.startsWith(FTT_PREFIX)) {
            return isModLoaded("tacz_first_to_third");
        }
        if (mixinClassName.startsWith(HANDYCAM_PREFIX)) {
            return isModLoaded("handycam");
        }
        if (mixinClassName.startsWith(PARCOOL_PREFIX)) {
            return isModLoaded("parcool");
        }
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    private static boolean isModLoaded(String modId) {
        try {
            return FMLLoader.getLoadingModList().getModFileById(modId) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }
}
