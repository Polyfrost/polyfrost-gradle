package org.polyfrost.lint.mixin;

import com.google.errorprone.BugPattern;
import com.google.errorprone.BugPattern.LinkType;
import com.google.errorprone.BugPattern.SeverityLevel;
import com.google.errorprone.ErrorProneFlags;
import com.google.errorprone.VisitorState;
import com.google.errorprone.bugpatterns.BugChecker;
import com.google.errorprone.bugpatterns.BugChecker.CompilationUnitTreeMatcher;
import com.google.errorprone.bugpatterns.UnusedVariable;
import com.google.errorprone.matchers.Description;
import com.google.errorprone.scanner.ErrorProneInjector;
import com.google.errorprone.util.ASTHelpers;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.Tree;
import com.sun.source.util.TreeScanner;
import com.sun.tools.javac.code.Symbol;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Runs Error Prone's {@link UnusedVariable}, which has no option for this, and drops its findings on {@code @Shadow}
 * fields that the mixin writes: the target class reads them. The rest is reported under the original check's name.
 */
@BugPattern(
        summary = "UnusedVariable without the @Shadow fields that a mixin only writes.",
        severity = SeverityLevel.ERROR,
        linkType = LinkType.NONE)
public final class MixinUnusedVariable extends BugChecker implements CompilationUnitTreeMatcher {
    private final UnusedVariable original;

    // ServiceLoader needs this one, Error Prone then calls the other
    public MixinUnusedVariable() {
        this(ErrorProneFlags.empty());
    }

    public MixinUnusedVariable(ErrorProneFlags flags) {
        original = ErrorProneInjector.create()
                .addBinding(ErrorProneFlags.class, flags)
                .getInstance(UnusedVariable.class);
    }

    @Override
    public Description matchCompilationUnit(CompilationUnitTree tree, VisitorState state) {
        List<Description> findings = new ArrayList<>();
        SeverityLevel severity = state.severityMap().getOrDefault(canonicalName(), defaultSeverity());
        original.matchCompilationUnit(
                tree,
                VisitorState.createConfiguredForCompilation(
                                state.context,
                                findings::add,
                                Map.of(original.canonicalName(), severity),
                                state.errorProneOptions())
                        .withPath(state.getPath()));
        if (findings.isEmpty()) {
            return Description.NO_MATCH;
        }
        Set<Symbol> referenced = referencedSymbols(tree);
        for (Description finding : findings) {
            Tree declaration = finding.position.getTree();
            // a field that is never read but still referenced can only be written
            if (!MixinTrees.hasAnnotation(declaration, MixinNames.SHADOW)
                    || !referenced.contains(ASTHelpers.getSymbol(declaration))) {
                state.reportMatch(finding);
            }
        }
        return Description.NO_MATCH;
    }

    private static Set<Symbol> referencedSymbols(CompilationUnitTree tree) {
        Set<Symbol> symbols = new HashSet<>();
        new TreeScanner<Void, Void>() {
            @Override
            public Void visitIdentifier(IdentifierTree node, Void unused) {
                symbols.add(ASTHelpers.getSymbol(node));
                return null;
            }

            @Override
            public Void visitMemberSelect(MemberSelectTree node, Void unused) {
                symbols.add(ASTHelpers.getSymbol(node));
                return super.visitMemberSelect(node, null);
            }
        }.scan(tree, null);
        return symbols;
    }
}
