package org.polyfrost.lint.mixin;

import com.google.errorprone.BugPattern;
import com.google.errorprone.BugPattern.LinkType;
import com.google.errorprone.BugPattern.SeverityLevel;
import com.google.errorprone.VisitorState;
import com.google.errorprone.bugpatterns.BugChecker;
import com.google.errorprone.bugpatterns.BugChecker.MethodTreeMatcher;
import com.google.errorprone.matchers.Description;
import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.MethodTree;
import org.polyfrost.lint.annotations.AllowInjector;

@BugPattern(
        summary = "@Overwrite replaces the whole target method. Use @WrapMethod instead.",
        severity = SeverityLevel.ERROR,
        linkType = LinkType.NONE,
        suppressionAnnotations = AllowInjector.Overwrite.class)
public final class NoOverwrite extends BugChecker implements MethodTreeMatcher {
    static final String MESSAGE = "@Overwrite replaces the whole target method, so every other mod's injection into"
            + " it fails or is lost. Use @WrapMethod instead and call original.call(...) to keep the original"
            + " body, or inject at the exact point you need to change.";

    @Override
    public Description matchMethod(MethodTree tree, VisitorState state) {
        AnnotationTree overwrite = MixinTrees.annotation(tree, MixinNames.OVERWRITE);
        if (overwrite == null) {
            return Description.NO_MATCH;
        }
        return buildDescription(overwrite).setMessage(MESSAGE).build();
    }
}
