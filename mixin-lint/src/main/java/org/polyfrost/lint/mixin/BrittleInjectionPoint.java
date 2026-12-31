package org.polyfrost.lint.mixin;

import com.google.errorprone.BugPattern;
import com.google.errorprone.BugPattern.LinkType;
import com.google.errorprone.BugPattern.SeverityLevel;
import com.google.errorprone.VisitorState;
import com.google.errorprone.bugpatterns.BugChecker;
import com.google.errorprone.bugpatterns.BugChecker.AnnotationTreeMatcher;
import com.google.errorprone.matchers.Description;
import com.google.errorprone.util.ASTHelpers;
import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.tools.javac.code.Symbol;
import java.util.Map;
import org.jspecify.annotations.Nullable;

@BugPattern(
        summary = "This injection point depends on the instructions around its target.",
        severity = SeverityLevel.ERROR,
        linkType = LinkType.NONE)
public final class BrittleInjectionPoint extends BugChecker implements AnnotationTreeMatcher {
    static final String INVOKE_ASSIGN_MESSAGE = "INVOKE_ASSIGN guesses where the result is stored, and lands right after"
            + " the call if it finds nothing. Use @ModifyExpressionValue if you only need the result, or match the"
            + " assignment with an @Expression and shift = At.Shift.AFTER.";
    static final String BEFORE_MESSAGE = "An injection point is already before its target. Shift.BEFORE puts it one"
            + " instruction too early, usually between the target's arguments. Remove the shift.";
    static final String BY_MESSAGE = "Shift.BY counts instructions, so it silently lands somewhere else when the target"
            + " method changes. Target the instruction you need, or match it with an @Expression.";
    static final String OPCODE_MESSAGE = "FIELD without an opcode matches both reads and writes of the field, so it can"
            + " silently gain a target. Add opcode = Opcodes.GETFIELD, PUTFIELD, GETSTATIC, or PUTSTATIC.";
    static final String LOCALS_MESSAGE = "LocalCapture needs the exact list of local variables, so any new one breaks it."
            + " Use @Local for the ones you need.";

    @Override
    public Description matchAnnotation(AnnotationTree tree, VisitorState state) {
        String message = message(tree);
        return message == null
                ? Description.NO_MATCH
                : buildDescription(tree).setMessage(message).build();
    }

    private static @Nullable String message(AnnotationTree tree) {
        String name = MixinTrees.annotationName(tree);
        Map<String, ExpressionTree> arguments = MixinTrees.arguments(tree);
        if (MixinNames.INJECT.equals(name)) {
            String capture = constant(arguments.get("locals"));
            return capture == null || capture.equals("NO_CAPTURE") ? null : LOCALS_MESSAGE;
        }
        if (!MixinNames.AT.equals(name)) {
            return null;
        }
        String point = ASTHelpers.constValue(arguments.get("value"), String.class);
        if ("INVOKE_ASSIGN".equals(point)) {
            return INVOKE_ASSIGN_MESSAGE;
        }
        if ("FIELD".equals(point) && !arguments.containsKey("opcode")) {
            return OPCODE_MESSAGE;
        }
        String shift = constant(arguments.get("shift"));
        if ("BEFORE".equals(shift)) {
            return BEFORE_MESSAGE;
        }
        return "BY".equals(shift) ? BY_MESSAGE : null;
    }

    private static @Nullable String constant(@Nullable ExpressionTree tree) {
        Symbol symbol = tree == null ? null : ASTHelpers.getSymbol(tree);
        return symbol == null ? null : symbol.getSimpleName().toString();
    }
}
