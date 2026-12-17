package org.polyfrost.lint.mixin;

import com.google.errorprone.BugPattern;
import com.google.errorprone.BugPattern.LinkType;
import com.google.errorprone.BugPattern.SeverityLevel;
import com.google.errorprone.VisitorState;
import com.google.errorprone.bugpatterns.BugChecker;
import com.google.errorprone.bugpatterns.BugChecker.MethodTreeMatcher;
import com.google.errorprone.matchers.Description;
import com.google.errorprone.util.ASTHelpers;
import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.MethodTree;
import com.sun.tools.javac.code.Symbol.ClassSymbol;
import java.util.Optional;
import org.polyfrost.lint.annotations.AllowInjector;
import org.polyfrost.lint.mixin.MixinTrees.MixinTarget;

@BugPattern(
        summary = "Open up Minecraft members with the class tweaker instead of @Accessor and @Invoker.",
        severity = SeverityLevel.ERROR,
        linkType = LinkType.NONE,
        suppressionAnnotations = AllowInjector.VanillaAccessor.class)
public final class VanillaAccessor extends BugChecker implements MethodTreeMatcher {
    static final String MESSAGE = "%s on %s: Minecraft classes can be opened up with the class tweaker instead."
            + " Check for a public getter first, then add an accessible entry for the member (plus mutable to assign"
            + " a final field) to <modid>.ct and use the member directly. Keep accessors for classes outside"
            + " Minecraft. An accessible private method also becomes final, so if a subclass declares the same"
            + " method, keep the invoker and say so in @AllowInjector.VanillaAccessor.";

    @Override
    public Description matchMethod(MethodTree tree, VisitorState state) {
        AnnotationTree accessor = MixinTrees.annotation(tree, MixinNames.ACCESSOR);
        if (accessor == null) {
            accessor = MixinTrees.annotation(tree, MixinNames.INVOKER);
        }
        ClassSymbol mixin = MixinTrees.mixinOwner(ASTHelpers.getSymbol(tree), state);
        if (accessor == null || mixin == null) {
            return Description.NO_MATCH;
        }
        Optional<MixinTarget> vanilla =
                MixinTrees.targets(mixin, state).stream().filter(MixinTarget::isVanilla).findFirst();
        if (vanilla.isEmpty()) {
            return Description.NO_MATCH;
        }
        String kind = accessor.getAnnotationType().toString();
        return buildDescription(accessor)
                .setMessage(String.format(MESSAGE, "@" + kind, vanilla.get().name()))
                .build();
    }
}
