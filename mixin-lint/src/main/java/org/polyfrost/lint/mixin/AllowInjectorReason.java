package org.polyfrost.lint.mixin;

import com.google.errorprone.BugPattern;
import com.google.errorprone.BugPattern.LinkType;
import com.google.errorprone.BugPattern.SeverityLevel;
import com.google.errorprone.VisitorState;
import com.google.errorprone.bugpatterns.BugChecker;
import com.google.errorprone.bugpatterns.BugChecker.AnnotationTreeMatcher;
import com.google.errorprone.matchers.Description;
import com.google.errorprone.util.ASTHelpers;
import com.google.errorprone.util.MoreAnnotations;
import com.sun.source.tree.AnnotationTree;
import java.util.Optional;

@BugPattern(
        summary = "@AllowInjector needs a reason that says why the safer injector does not work.",
        severity = SeverityLevel.ERROR,
        linkType = LinkType.NONE,
        suppressionAnnotations = {})
public final class AllowInjectorReason extends BugChecker implements AnnotationTreeMatcher {
    static final String MESSAGE = "@AllowInjector needs a reason. Write why the safer injector does not work here,"
            + " e.g. @AllowInjector(reason = \"Other mods must not see this call, so it cannot be wrapped\").";

    @Override
    public Description matchAnnotation(AnnotationTree tree, VisitorState state) {
        if (!MixinNames.ALLOW_INJECTOR.equals(MixinTrees.annotationName(tree))) {
            return Description.NO_MATCH;
        }
        Optional<String> reason = MoreAnnotations.getStringValue(ASTHelpers.getAnnotationMirror(tree), "reason");
        if (reason.isPresent() && !reason.get().isBlank()) {
            return Description.NO_MATCH;
        }
        return buildDescription(tree).setMessage(MESSAGE).build();
    }
}
