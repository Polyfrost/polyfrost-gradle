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
import com.sun.source.tree.CompilationUnitTree;
import com.sun.tools.javac.code.Symbol.ClassSymbol;
import java.util.Set;
import javax.annotation.processing.Generated;

@BugPattern(
        summary = "Java is only for mixins and the classes Mixin itself loads. Write everything else in Kotlin.",
        severity = SeverityLevel.ERROR,
        linkType = LinkType.NONE)
public final class PreferKotlin extends BugChecker implements ClassTreeMatcher {
    static final String MESSAGE = "Write %s in Kotlin. Only mixins, mixin config plugins and other classes that extend"
            + " Mixin's own types stay in Java. If this one really has to be Java, add"
            + " @SuppressWarnings(\"PreferKotlin\") with a comment that says why.";
    private static final String MIXIN_PACKAGE = "org.spongepowered.asm.";

    private final Set<String> javaPackages;

    public PreferKotlin() {
        this(ErrorProneFlags.empty());
    }

    public PreferKotlin(ErrorProneFlags flags) {
        this.javaPackages = PolyfrostFlags.javaPackages(flags);
    }

    @Override
    public Description matchClass(ClassTree tree, VisitorState state) {
        if (!(state.getPath().getParentPath().getLeaf() instanceof CompilationUnitTree)) {
            return Description.NO_MATCH;
        }
        ClassSymbol symbol = ASTHelpers.getSymbol(tree);
        if (MixinTrees.isMixin(symbol, state)
                || extendsMixinType(symbol, state)
                || ASTHelpers.hasAnnotation(symbol, Generated.class.getName(), state)
                || inJavaPackage(symbol)) {
            return Description.NO_MATCH;
        }
        return buildDescription(tree).setMessage(String.format(MESSAGE, symbol.getSimpleName())).build();
    }

    private static boolean extendsMixinType(ClassSymbol symbol, VisitorState state) {
        return state.getTypes().closure(symbol.type).stream()
                .anyMatch(type -> type.tsym.getQualifiedName().toString().startsWith(MIXIN_PACKAGE));
    }

    private boolean inJavaPackage(ClassSymbol symbol) {
        String name = symbol.packge().getQualifiedName() + ".";
        return javaPackages.stream().anyMatch(javaPackage -> name.startsWith(javaPackage + "."));
    }
}
