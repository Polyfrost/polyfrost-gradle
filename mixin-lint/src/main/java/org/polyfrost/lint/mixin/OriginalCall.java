package org.polyfrost.lint.mixin;

import com.google.errorprone.BugPattern;
import com.google.errorprone.BugPattern.LinkType;
import com.google.errorprone.BugPattern.SeverityLevel;
import com.google.errorprone.VisitorState;
import com.google.errorprone.bugpatterns.BugChecker;
import com.google.errorprone.bugpatterns.BugChecker.MethodTreeMatcher;
import com.google.errorprone.matchers.Description;
import com.google.errorprone.util.ASTHelpers;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.VariableTree;
import com.sun.tools.javac.code.Symbol.VarSymbol;
import com.sun.tools.javac.code.Type;
import com.sun.tools.javac.code.Types;
import java.util.List;
import java.util.stream.Collectors;
import org.polyfrost.lint.annotations.AllowInjector;

@BugPattern(
        summary = "@WrapOperation handlers must call original.call(...) on at least one path, @WrapMethod handlers"
                + " on every path, and both at most once on each path.",
        severity = SeverityLevel.ERROR,
        linkType = LinkType.NONE,
        suppressionAnnotations = AllowInjector.OriginalCall.class)
public final class OriginalCall extends BugChecker implements MethodTreeMatcher {
    static final String NEVER_MESSAGE = "This handler never calls original.call(...), so the wrapped code and every"
            + " other mod's wrapper around it never run. Call original.call(...) on at least one path. To skip"
            + " the call on purpose, use @WrapWithCondition for void calls, or call original.call(...) on the"
            + " paths that keep it.";
    static final String SKIPS_METHOD_MESSAGE = "This @WrapMethod can return without original.call(...), which skips"
            + " every other mod's injection into the method, also the ones at HEAD. To skip the method, use"
            + " @Inject(at = @At(\"HEAD\"), cancellable = true, order = 1100), so other mods' HEAD injections"
            + " still run first.";
    static final String REPEATED_MESSAGE = "original.call(...) can run more than once on one path, so the wrapped"
            + " code and other mods' wrappers run twice. Call it once, store the result in a local, and reuse it."
            + " Calls in separate if/else or switch branches are fine. If the second run is on purpose, such as an extra"
            + " draw pass, keep it and say so with @AllowInjector.OriginalCall: calling the method directly instead"
            + " goes around other mods' wrappers.";
    static final String LOOP_MESSAGE = "original.call(...) is inside a loop, so the wrapped code and other mods'"
            + " wrappers can run many times. Call it once outside the loop if you can, and reuse the result.";

    static final String ARGUMENT_COUNT_MESSAGE = "The wrapped code takes %d argument%s (%s), but this passes %d."
            + " MixinExtras throws when the call runs. Pass every parameter in front of the Operation, in order.";
    static final String ARGUMENT_TYPE_MESSAGE = "This passes %s where the wrapped code takes %s. original.call(...)"
            + " does not convert its arguments, so it throws a ClassCastException when it runs.";

    @Override
    public Description matchMethod(MethodTree tree, VisitorState state) {
        if (tree.getBody() == null
                || !(MixinTrees.hasAnnotation(tree, MixinNames.WRAP_OPERATION)
                        || MixinTrees.hasAnnotation(tree, MixinNames.WRAP_METHOD))) {
            return Description.NO_MATCH;
        }
        VariableTree operationParameter = null;
        for (VariableTree parameter : tree.getParameters()) {
            VarSymbol symbol = ASTHelpers.getSymbol(parameter);
            if (MixinTrees.isType(symbol.type, MixinNames.OPERATION)) {
                operationParameter = parameter;
                break;
            }
        }
        if (operationParameter == null) {
            return Description.NO_MATCH;
        }
        OperationCalls calls = OperationCalls.analyze(ASTHelpers.getSymbol(operationParameter), tree.getBody());
        checkArguments(tree, operationParameter, calls, state);
        if (calls.escaped()) {
            return Description.NO_MATCH;
        }
        if (MixinTrees.hasAnnotation(tree, MixinNames.WRAP_METHOD)) {
            if (calls.canReturnWithoutCall()) {
                state.reportMatch(buildDescription(operationParameter).setMessage(SKIPS_METHOD_MESSAGE).build());
            }
        } else if (calls.neverCalls()) {
            state.reportMatch(buildDescription(operationParameter).setMessage(NEVER_MESSAGE).build());
        }
        MethodInvocationTree repeated = calls.repeatedCall();
        if (repeated != null) {
            state.reportMatch(buildDescription(repeated).setMessage(REPEATED_MESSAGE).build());
        }
        for (MethodInvocationTree loopCall : calls.loopCalls()) {
            if (loopCall != repeated) {
                state.reportMatch(MixinTrees.softSeverity(
                                buildDescription(loopCall).setMessage(LOOP_MESSAGE), this, state)
                        .build());
            }
        }
        return Description.NO_MATCH;
    }

    // call(...) takes Object..., so javac accepts anything, and MixinExtras only casts the arguments when the call runs
    private void checkArguments(
            MethodTree tree, VariableTree operationParameter, OperationCalls calls, VisitorState state) {
        List<Type> expected = tree.getParameters().stream()
                .takeWhile(parameter -> parameter != operationParameter)
                .map(parameter -> ASTHelpers.getSymbol(parameter).type)
                .toList();
        for (MethodInvocationTree call : calls.calls()) {
            List<Type> passed = call.getArguments().stream().map(ASTHelpers::getType).toList();
            if (passed.contains(null) || (passed.size() == 1 && state.getTypes().isArray(passed.get(0)))) {
                continue;
            }
            if (passed.size() != expected.size()) {
                String types = expected.stream().map(OriginalCall::simpleName).collect(Collectors.joining(", "));
                state.reportMatch(buildDescription(call)
                        .setMessage(String.format(
                                ARGUMENT_COUNT_MESSAGE,
                                expected.size(),
                                expected.size() == 1 ? "" : "s",
                                types,
                                passed.size()))
                        .build());
                continue;
            }
            for (int i = 0; i < expected.size(); i++) {
                if (!canPass(passed.get(i), expected.get(i), state)) {
                    state.reportMatch(buildDescription(call.getArguments().get(i))
                            .setMessage(String.format(
                                    ARGUMENT_TYPE_MESSAGE, simpleName(passed.get(i)), simpleName(expected.get(i))))
                            .build());
                }
            }
        }
    }

    private static boolean canPass(Type passed, Type expected, VisitorState state) {
        Types types = state.getTypes();
        if (!expected.isPrimitive()) {
            return types.isCastable(types.boxedTypeOrType(passed), types.erasure(expected));
        }
        Type unboxed = types.unboxedTypeOrType(passed);
        return unboxed.isPrimitive()
                ? unboxed.hasTag(expected.getTag())
                : types.isCastable(passed, types.boxedClass(expected).type);
    }

    private static String simpleName(Type type) {
        return type.isPrimitive() || type.tsym == null ? type.baseType().toString() : type.tsym.getSimpleName().toString();
    }
}
