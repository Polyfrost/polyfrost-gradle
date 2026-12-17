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
        summary = "@Redirect breaks every other mod's injection into the same call. Use @WrapOperation instead.",
        severity = SeverityLevel.ERROR,
        linkType = LinkType.NONE,
        suppressionAnnotations = AllowInjector.Redirect.class)
public final class NoRedirect extends BugChecker implements MethodTreeMatcher {
    static final String MESSAGE = "@Redirect breaks other mods' injections into the same call, and only one mod can"
            + " redirect it. Use @WrapOperation instead, take an Operation<...> original parameter, and call"
            + " original.call(...) where the original call should run.";

    @Override
    public Description matchMethod(MethodTree tree, VisitorState state) {
        AnnotationTree redirect = MixinTrees.annotation(tree, MixinNames.REDIRECT);
        if (redirect == null) {
            return Description.NO_MATCH;
        }
        return buildDescription(redirect).setMessage(MESSAGE).build();
    }
}
