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

@BugPattern(
        summary = "@AllowInjector.* needs a short reason that says why the safer option does not work.",
        severity = SeverityLevel.ERROR,
        linkType = LinkType.NONE,
        suppressionAnnotations = {})
public final class AllowInjectorReason extends BugChecker implements AnnotationTreeMatcher {
    static final int MAX_LENGTH = 100;
    static final String MESSAGE = "@AllowInjector needs a reason. Write why the safer option does not work here,"
            + " e.g. @AllowInjector.Redirect(reason = \"Other mods must not see this call\").";
    static final String LENGTH_MESSAGE = "This reason is %d characters long. Keep it to " + MAX_LENGTH
            + " or fewer: name the one fact that rules out the safer option.";

    @Override
    public Description matchAnnotation(AnnotationTree tree, VisitorState state) {
        String name = MixinTrees.annotationName(tree);
        if (name == null || !name.startsWith(MixinNames.ALLOW_INJECTOR + ".")) {
            return Description.NO_MATCH;
        }
        String reason = MoreAnnotations.getStringValue(ASTHelpers.getAnnotationMirror(tree), "reason")
                .orElse("")
                .strip();
        if (reason.isEmpty()) {
            return buildDescription(tree).setMessage(MESSAGE).build();
        }
        if (reason.length() > MAX_LENGTH) {
            return buildDescription(tree).setMessage(String.format(LENGTH_MESSAGE, reason.length())).build();
        }
        return Description.NO_MATCH;
    }
}
