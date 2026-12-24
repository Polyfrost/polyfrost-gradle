package org.polyfrost.mixin;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

/**
 * The plugin polyfrost-gradle adds to every mixin config that doesn't name one. It leaves out {@code @Pseudo} mixins
 * whose target doesn't exist, usually because the mod it belongs to isn't installed. Mixin would log an "Error loading
 * class" warning for each of them.
 *
 * <p>A mod that needs more extends this class, or {@link PolyfrostConstraintsPlugin} if it uses MixinConstraints, and
 * calls {@code super} in the methods it overrides. Mixin doesn't ask {@link #shouldApplyMixin} about mixins that
 * {@link #getMixins} returns, so those aren't filtered.
 */
public class PolyfrostMixinPlugin implements IMixinConfigPlugin {
    private static final String PSEUDO = "Lorg/spongepowered/asm/mixin/Pseudo;";

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public @Nullable String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return exists(targetClassName) || !isPseudo(mixinClassName);
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public @Nullable List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    private static boolean exists(String className) {
        try (InputStream in = MixinService.getService().getResourceAsStream(className.replace('.', '/') + ".class")) {
            return in != null;
        } catch (IOException e) {
            return true;
        }
    }

    private static boolean isPseudo(String mixinClassName) {
        try {
            List<AnnotationNode> annotations = MixinService.getService().getBytecodeProvider().getClassNode(mixinClassName).invisibleAnnotations;
            return annotations != null && annotations.stream().anyMatch(annotation -> annotation.desc.equals(PSEUDO));
        } catch (ClassNotFoundException | IOException e) {
            return false;
        }
    }
}
