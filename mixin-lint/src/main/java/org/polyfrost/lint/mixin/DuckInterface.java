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
import com.sun.source.tree.Tree;
import com.sun.tools.javac.code.Symbol.ClassSymbol;
import com.sun.tools.javac.code.Type;
import java.util.List;
import java.util.Set;
import org.polyfrost.lint.annotations.AllowInjector;
import org.polyfrost.lint.mixin.MixinTrees.MixinTarget;

@BugPattern(
        summary = "Give Minecraft classes a mixin's interface with class tweaker interface injection, so callers need"
                + " no cast.",
        severity = SeverityLevel.ERROR,
        linkType = LinkType.NONE,
        suppressionAnnotations = AllowInjector.DuckInterface.class)
public final class DuckInterface extends BugChecker implements ClassTreeMatcher {
    static final String MESSAGE = "This mixin adds %s to %s, so other code has to cast to reach it. Add"
            + " `inject-interface %s %s` to the class tweaker so the class has the interface at compile time and"
            + " the cast goes away. The mixin keeps implementing it, and each interface method needs a default body"
            + " (for example one that throws), because the class only gets the real one from the mixin at runtime.";
    private static final Set<String> NO_INTERFACE_INJECTION = Set.of("neoforge", "forge");

    private final boolean enabled;

    public DuckInterface() {
        this(ErrorProneFlags.empty());
    }

    public DuckInterface(ErrorProneFlags flags) {
        this.enabled = PolyfrostFlags.loader(flags).filter(NO_INTERFACE_INJECTION::contains).isEmpty();
    }

    @Override
    public Description matchClass(ClassTree tree, VisitorState state) {
        ClassSymbol mixin = ASTHelpers.getSymbol(tree);
        if (!enabled || !MixinTrees.isMixin(mixin, state)) {
            return Description.NO_MATCH;
        }
        List<MixinTarget> vanilla = MixinTrees.targets(mixin, state).stream()
                .filter(target -> target.isVanilla() && target.symbol() != null)
                .toList();
        for (Tree implemented : tree.getImplementsClause()) {
            Type type = ASTHelpers.getType(implemented);
            if (type == null || type.isErroneous() || !(type.tsym instanceof ClassSymbol duck) || isJdk(duck)) {
                continue;
            }
            for (MixinTarget target : vanilla) {
                if (!target.symbol().isSubClass(duck, state.getTypes())) {
                    state.reportMatch(buildDescription(implemented)
                            .setMessage(String.format(MESSAGE, duck.getSimpleName(), target.symbol().getSimpleName(),
                                    internalName(target.symbol()), internalName(duck)))
                            .build());
                    break;
                }
            }
        }
        return Description.NO_MATCH;
    }

    private static boolean isJdk(ClassSymbol symbol) {
        String name = symbol.getQualifiedName().toString();
        return name.startsWith("java.") || name.startsWith("javax.") || name.startsWith("kotlin.");
    }

    private static String internalName(ClassSymbol symbol) {
        return symbol.flatName().toString().replace('.', '/');
    }
}
