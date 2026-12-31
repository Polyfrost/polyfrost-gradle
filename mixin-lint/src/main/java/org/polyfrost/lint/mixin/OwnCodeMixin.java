package org.polyfrost.lint.mixin;

import com.google.errorprone.BugPattern;
import com.google.errorprone.BugPattern.LinkType;
import com.google.errorprone.BugPattern.SeverityLevel;
import com.google.errorprone.ErrorProneFlags;
import com.google.errorprone.VisitorState;
import com.google.errorprone.bugpatterns.BugChecker;
import com.google.errorprone.bugpatterns.BugChecker.ClassTreeMatcher;
import com.google.errorprone.matchers.Description;
import com.google.errorprone.util.ASTHelpers;
import com.sun.source.tree.ClassTree;
import com.sun.tools.javac.code.Symbol.ClassSymbol;
import java.util.Set;
import org.polyfrost.lint.mixin.MixinTrees.MixinTarget;

@BugPattern(
        summary = "Change our own code instead of mixing into it.",
        severity = SeverityLevel.ERROR,
        linkType = LinkType.NONE)
public final class OwnCodeMixin extends BugChecker implements ClassTreeMatcher {
    static final String MESSAGE = "This mixin targets %s, which is our own code. Add an API, event, or setting there and"
            + " use that, because a mixin breaks as soon as the class changes.";

    private final Set<String> packages;
    private final Set<String> allowed;

    public OwnCodeMixin() {
        this(ErrorProneFlags.empty());
    }

    public OwnCodeMixin(ErrorProneFlags flags) {
        this.packages = PolyfrostFlags.noMixinPackages(flags);
        this.allowed = PolyfrostFlags.allowMixinPackages(flags);
    }

    @Override
    public Description matchClass(ClassTree tree, VisitorState state) {
        ClassSymbol mixin = ASTHelpers.getSymbol(tree);
        if (packages.isEmpty() || !MixinTrees.isMixin(mixin, state)) {
            return Description.NO_MATCH;
        }
        return MixinTrees.targets(mixin, state).stream()
                .map(MixinTarget::name)
                .filter(name -> isIn(packages, name) && !isIn(allowed, name))
                .findFirst()
                .map(name -> buildDescription(tree).setMessage(String.format(MESSAGE, name)).build())
                .orElse(Description.NO_MATCH);
    }

    private static boolean isIn(Set<String> packages, String name) {
        return packages.stream().anyMatch(parent -> name.startsWith(parent + "."));
    }
}
