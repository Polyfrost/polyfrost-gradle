package org.polyfrost.lint.mixin;

import com.google.errorprone.BugPattern;
import com.google.errorprone.BugPattern.LinkType;
import com.google.errorprone.BugPattern.SeverityLevel;
import com.google.errorprone.VisitorState;
import com.google.errorprone.bugpatterns.BugChecker;
import com.google.errorprone.bugpatterns.BugChecker.ClassTreeMatcher;
import com.google.errorprone.fixes.SuggestedFix;
import com.google.errorprone.fixes.SuggestedFixes;
import com.google.errorprone.matchers.Description;
import com.google.errorprone.util.ASTHelpers;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.Tree;
import java.util.EnumSet;
import java.util.Set;
import javax.lang.model.element.Modifier;

@BugPattern(
        summary = "Mixin classes are package-private and abstract, because no other code can use or create them.",
        severity = SeverityLevel.ERROR,
        linkType = LinkType.NONE)
public final class MixinClassModifiers extends BugChecker implements ClassTreeMatcher {
    static final String MESSAGE = "Declare this mixin as `%sclass %s`. Mixin merges it into its target, so no other"
            + " code can use or create it.";
    private static final Set<Modifier> UNWANTED =
            Set.of(Modifier.PUBLIC, Modifier.PROTECTED, Modifier.PRIVATE, Modifier.FINAL);

    @Override
    public Description matchClass(ClassTree tree, VisitorState state) {
        // the target implements an interface mixin at runtime, from its own package, so that has to stay public
        if (tree.getKind() != Tree.Kind.CLASS || !MixinTrees.isMixin(ASTHelpers.getSymbol(tree), state)) {
            return Description.NO_MATCH;
        }
        Set<Modifier> current = tree.getModifiers().getFlags();
        Set<Modifier> wanted = EnumSet.of(Modifier.ABSTRACT);
        wanted.addAll(current);
        wanted.removeAll(UNWANTED);
        if (wanted.equals(current)) {
            return Description.NO_MATCH;
        }
        StringBuilder modifiers = new StringBuilder();
        wanted.forEach(modifier -> modifiers.append(modifier).append(' '));
        SuggestedFix.Builder fix = SuggestedFix.builder();
        SuggestedFixes.removeModifiers(tree.getModifiers(), state, UNWANTED).ifPresent(fix::merge);
        SuggestedFixes.addModifiers(tree, state, Modifier.ABSTRACT).ifPresent(fix::merge);
        return buildDescription(tree)
                .setMessage(String.format(MESSAGE, modifiers, tree.getSimpleName()))
                .addFix(fix.build())
                .build();
    }
}
