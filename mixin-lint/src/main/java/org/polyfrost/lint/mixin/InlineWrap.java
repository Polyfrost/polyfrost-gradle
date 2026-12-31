package org.polyfrost.lint.mixin;

import com.google.errorprone.BugPattern;
import com.google.errorprone.BugPattern.LinkType;
import com.google.errorprone.BugPattern.SeverityLevel;
import com.google.errorprone.VisitorState;
import com.google.errorprone.bugpatterns.BugChecker;
import com.google.errorprone.bugpatterns.BugChecker.MethodTreeMatcher;
import com.google.errorprone.matchers.Description;
import com.google.errorprone.util.ASTHelpers;
import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.NewArrayTree;
import com.sun.source.tree.VariableTree;
import java.util.List;

@BugPattern(
        summary = "A handler named <modid>$inline$<name> must be one Polydium's OperationInliner can inline.",
        severity = SeverityLevel.ERROR,
        linkType = LinkType.NONE,
        suppressionAnnotations = {})
public final class InlineWrap extends BugChecker implements MethodTreeMatcher {
    static final String MARKER = "$inline$";
    static final String NO_OPERATION_MESSAGE = "This handler has no Operation for Polydium's OperationInliner to"
            + " remove. Only @WrapOperation and @WrapMethod handlers have one, so drop " + MARKER
            + " from the name.";
    static final String NOT_A_CALL_MESSAGE = "Polydium's OperationInliner only inlines wrapped method calls. This one"
            + " wraps a field access or a constructor and still allocates, so drop " + MARKER + " from the name.";
    static final String NOT_INLINABLE_MESSAGE = "Polydium's OperationInliner only inlines a handler with one"
            + " Operation parameter that calls original.call(...) exactly once, outside any loop, and uses"
            + " original for nothing else. This one still allocates. Work out the arguments first and call"
            + " original.call(...) once, or drop " + MARKER + " from the name.";

    // shortcut: the inliner also needs a primitive result unboxed right away; checking that needs the bytecode shape
    @Override
    public Description matchMethod(MethodTree tree, VisitorState state) {
        if (!tree.getName().toString().contains(MARKER) || tree.getBody() == null) {
            return Description.NO_MATCH;
        }
        List<? extends VariableTree> operations = tree.getParameters().stream()
                .filter(parameter -> MixinTrees.isType(ASTHelpers.getSymbol(parameter).type, MixinNames.OPERATION))
                .toList();
        if (operations.isEmpty()) {
            return buildDescription(tree).setMessage(NO_OPERATION_MESSAGE).build();
        }
        if (wrapsNoCall(tree)) {
            return buildDescription(tree).setMessage(NOT_A_CALL_MESSAGE).build();
        }
        OperationCalls calls = OperationCalls.analyze(ASTHelpers.getSymbol(operations.get(0)), tree.getBody());
        if (operations.size() > 1 || calls.escaped() || calls.callCount() != 1 || !calls.loopCalls().isEmpty()) {
            return buildDescription(tree).setMessage(NOT_INLINABLE_MESSAGE).build();
        }
        return Description.NO_MATCH;
    }

    private static boolean wrapsNoCall(MethodTree tree) {
        AnnotationTree wrap = MixinTrees.annotation(tree, MixinNames.WRAP_OPERATION);
        if (wrap == null) {
            return false;
        }
        ExpressionTree at = MixinTrees.arguments(wrap).get("at");
        List<? extends ExpressionTree> points =
                at instanceof NewArrayTree array ? array.getInitializers() : at == null ? List.of() : List.of(at);
        for (ExpressionTree point : points) {
            if (point instanceof AnnotationTree annotation) {
                String kind = ASTHelpers.constValue(MixinTrees.arguments(annotation).get("value"), String.class);
                if ("FIELD".equals(kind) || "NEW".equals(kind)) {
                    return true;
                }
            }
        }
        return false;
    }
}
