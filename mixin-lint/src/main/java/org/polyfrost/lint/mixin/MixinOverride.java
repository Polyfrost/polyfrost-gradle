package org.polyfrost.lint.mixin;

import com.google.errorprone.BugPattern;
import com.google.errorprone.BugPattern.LinkType;
import com.google.errorprone.BugPattern.SeverityLevel;
import com.google.errorprone.VisitorState;
import com.google.errorprone.bugpatterns.BugChecker;
import com.google.errorprone.bugpatterns.BugChecker.MethodTreeMatcher;
import com.google.errorprone.matchers.Description;
import com.google.errorprone.util.ASTHelpers;
import com.google.errorprone.util.MoreAnnotations;
import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.Tree;
import com.sun.tools.javac.code.Symbol.ClassSymbol;
import com.sun.tools.javac.code.Symbol.MethodSymbol;
import com.sun.tools.javac.code.Type;
import java.util.Optional;
import javax.lang.model.element.Modifier;
import org.polyfrost.lint.annotations.AllowInjector;

@BugPattern(
        summary = "A mixin method that overrides a superclass method clashes with other mods. Inject into the"
                + " parent method and check instanceof instead.",
        severity = SeverityLevel.WARNING,
        linkType = LinkType.NONE,
        suppressionAnnotations = AllowInjector.MixinOverride.class)
public final class MixinOverride extends BugChecker implements MethodTreeMatcher {
    @Override
    public Description matchMethod(MethodTree tree, VisitorState state) {
        MethodSymbol method = ASTHelpers.getSymbol(tree);
        ClassSymbol mixin = MixinTrees.mixinOwner(method, state);
        if (mixin == null
                || method.isConstructor()
                || method.isStatic()
                || tree.getModifiers().getFlags().contains(Modifier.PRIVATE)
                || MixinTrees.hasAnnotation(tree, MixinNames.SHADOW)
                || MixinTrees.hasAnnotation(tree, MixinNames.OVERWRITE)
                || MixinTrees.hasAnnotation(tree, MixinNames.INTRINSIC)
                || MixinTrees.isInjector(tree)) {
            return Description.NO_MATCH;
        }
        Optional<MethodSymbol> overridden = ASTHelpers.streamSuperMethods(method, state.getTypes())
                .filter(superMethod -> !superMethod.owner.isInterface())
                .findFirst();
        if (overridden.isEmpty()) {
            return Description.NO_MATCH;
        }
        AnnotationTree override = MixinTrees.annotation(tree, Override.class.getName());
        Tree position = override != null ? override : tree;
        String parent = overridden.get().owner.getSimpleName() + "." + method.getSimpleName() + "()";
        String message = "This method overrides " + parent + ", so Mixin adds a new override to the target."
                + " If another mod adds the same override, the two clash and only one wins. Mix into "
                + parent + " instead and check `this instanceof " + mixinTargetName(mixin) + "` there.";
        return buildDescription(position).setMessage(message).build();
    }

    private static String mixinTargetName(ClassSymbol mixin) {
        return MoreAnnotations.getAnnotation(mixin, MixinNames.MIXIN)
                .flatMap(annotation -> MoreAnnotations.getTypes(annotation, "value").stream().findFirst())
                .map(type -> type instanceof Type javacType && !javacType.isErroneous()
                        ? javacType.tsym.getSimpleName().toString()
                        : null)
                .orElse("TheTarget");
    }
}
