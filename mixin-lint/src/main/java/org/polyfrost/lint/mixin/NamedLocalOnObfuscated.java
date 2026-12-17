package org.polyfrost.lint.mixin;

import com.google.errorprone.BugPattern;
import com.google.errorprone.BugPattern.LinkType;
import com.google.errorprone.BugPattern.SeverityLevel;
import com.google.errorprone.ErrorProneFlags;
import com.google.errorprone.VisitorState;
import com.google.errorprone.bugpatterns.BugChecker;
import com.google.errorprone.bugpatterns.BugChecker.MethodTreeMatcher;
import com.google.errorprone.matchers.Description;
import com.google.errorprone.util.ASTHelpers;
import com.google.errorprone.util.MoreAnnotations;
import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.VariableTree;
import java.util.List;
import java.util.Optional;
import org.polyfrost.lint.annotations.AllowInjector;

@BugPattern(
        summary = "Named locals work in a dev run but fail in production on obfuscated Minecraft versions (below"
                + " 26.1). Use ordinal or argsOnly instead.",
        severity = SeverityLevel.ERROR,
        linkType = LinkType.NONE,
        suppressionAnnotations = AllowInjector.NamedLocalOnObfuscated.class)
public final class NamedLocalOnObfuscated extends BugChecker implements MethodTreeMatcher {
    private final Optional<McVersion> version;

    public NamedLocalOnObfuscated() {
        this(ErrorProneFlags.empty());
    }

    public NamedLocalOnObfuscated(ErrorProneFlags flags) {
        this.version = PolyfrostFlags.mcVersion(flags);
    }

    @Override
    public Description matchMethod(MethodTree tree, VisitorState state) {
        if (version.isEmpty() || !version.get().isObfuscated()) {
            return Description.NO_MATCH;
        }
        AnnotationTree modifyVariable = MixinTrees.annotation(tree, MixinNames.MODIFY_VARIABLE);
        if (modifyVariable != null && named(modifyVariable)) {
            state.reportMatch(buildDescription(modifyVariable).setMessage(message("@ModifyVariable")).build());
        }
        for (VariableTree parameter : tree.getParameters()) {
            AnnotationTree local = MixinTrees.annotation(parameter, MixinNames.LOCAL);
            if (local != null && named(local)) {
                state.reportMatch(buildDescription(local).setMessage(message("@Local")).build());
            }
        }
        return Description.NO_MATCH;
    }

    private static boolean named(AnnotationTree annotation) {
        return !MoreAnnotations.getValue(ASTHelpers.getAnnotationMirror(annotation), "name")
                .map(value -> MoreAnnotations.asStrings(value).toList())
                .orElse(List.of())
                .isEmpty();
    }

    private String message(String annotation) {
        return annotation + "(name = ...) works in a dev run but silently fails in production on Minecraft "
                + version.orElseThrow() + ", because obfuscated builds have no local variable names. Use"
                + " ordinal = <n> (the n-th local of that type) instead. For a parameter of the enclosing method, take it"
                + " after the handler's own parameters where the injector allows that, or use argsOnly = true.";
    }
}
