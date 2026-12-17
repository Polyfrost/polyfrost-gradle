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
        summary = "@ModifyArgs allocates an Args array on every call and hides the argument types. Use several"
                + " @ModifyArg injectors instead.",
        severity = SeverityLevel.WARNING,
        linkType = LinkType.NONE,
        suppressionAnnotations = AllowInjector.ModifyArgs.class)
public final class ModifyArgs extends BugChecker implements MethodTreeMatcher {
    static final String MESSAGE = "@ModifyArgs allocates an Args array on every call and loses the argument types."
            + " Use one @ModifyArg per argument you change instead, with index = <argument position>.";

    @Override
    public Description matchMethod(MethodTree tree, VisitorState state) {
        AnnotationTree modifyArgs = MixinTrees.annotation(tree, MixinNames.MODIFY_ARGS);
        if (modifyArgs == null) {
            return Description.NO_MATCH;
        }
        return buildDescription(modifyArgs).setMessage(MESSAGE).build();
    }
}
