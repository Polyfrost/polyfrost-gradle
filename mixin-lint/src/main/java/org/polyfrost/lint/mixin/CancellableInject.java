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
import com.sun.source.tree.BlockTree;
import com.sun.source.tree.BreakTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.ContinueTree;
import com.sun.source.tree.ExpressionStatementTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.IfTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.ReturnTree;
import com.sun.source.tree.StatementTree;
import com.sun.source.tree.SynchronizedTree;
import com.sun.source.tree.ThrowTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.TryTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.tree.YieldTree;
import com.sun.source.util.TreeScanner;
import com.sun.tools.javac.code.Symbol;
import java.util.List;
import java.util.Optional;
import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.AnnotationValue;
import org.jspecify.annotations.Nullable;
import org.polyfrost.lint.annotations.AllowInjector;

@BugPattern(
        summary = "Cancelling skips every later injection in the method. Cancel at HEAD to skip a method in some"
                + " cases, not to replace it or to skip a single call.",
        severity = SeverityLevel.ERROR,
        linkType = LinkType.NONE,
        suppressionAnnotations = AllowInjector.CancellableInject.class)
public final class CancellableInject extends BugChecker implements MethodTreeMatcher {
    static final String ALWAYS_MESSAGE = "This @Inject cancels at HEAD on every call, so it replaces the whole"
            + " method, and other mods' injections after HEAD never run. Change only what you need with"
            + " @WrapOperation, @ModifyExpressionValue or @ModifyReturnValue. If the method really has to go, say"
            + " why with @AllowInjector.CancellableInject(reason = ...).";
    static final String SOMETIMES_MESSAGE = "Cancelling here stops the rest of the method, so injections from other"
            + " mods after this point never run. To skip or replace one call or result, use @WrapOperation,"
            + " @WrapWithCondition or @ModifyReturnValue. If the rest of the method must not run, say why with"
            + " @AllowInjector.CancellableInject(reason = ...).";
    static final String INLINE_HINT = " Allocation is no reason to cancel: on a hot path, name the wrap handler"
            + " %sinline$<name> and call original.call(...) once, so Polydium's OperationInliner removes the"
            + " Operation allocation.";

    private final String inlineHint;

    public CancellableInject() {
        this(ErrorProneFlags.empty());
    }

    public CancellableInject(ErrorProneFlags flags) {
        String prefix = PolyfrostFlags.modId(flags).map(MixinTrees::prefix).orElse("<modid>$");
        this.inlineHint = String.format(INLINE_HINT, prefix);
    }

    @Override
    public Description matchMethod(MethodTree tree, VisitorState state) {
        AnnotationTree inject = MixinTrees.annotation(tree, MixinNames.INJECT);
        Tree position = null;
        Symbol callback = null;
        if (inject != null && cancellable(inject)) {
            position = MixinTrees.argumentTree(inject, "cancellable");
            callback = callbackParameter(tree);
        }
        if (position == null) {
            for (VariableTree parameter : tree.getParameters()) {
                AnnotationTree sugar = MixinTrees.annotation(parameter, MixinNames.CANCELLABLE);
                if (sugar != null) {
                    position = sugar;
                    callback = ASTHelpers.getSymbol(parameter);
                    break;
                }
            }
        }
        if (position == null) {
            return Description.NO_MATCH;
        }
        if (inject != null && atHead(inject)) {
            boolean always = callback != null
                    && tree.getBody() != null
                    && alwaysCancels(tree.getBody().getStatements(), callback);
            return always
                    ? buildDescription(position).setMessage(ALWAYS_MESSAGE).build()
                    : Description.NO_MATCH;
        }
        return MixinTrees.softSeverity(
                        buildDescription(position).setMessage(SOMETIMES_MESSAGE + inlineHint), this, state)
                .build();
    }

    private static boolean cancellable(AnnotationTree inject) {
        return MoreAnnotations.getBooleanValue(ASTHelpers.getAnnotationMirror(inject), "cancellable")
                .orElse(false);
    }

    private static boolean atHead(AnnotationTree inject) {
        Optional<AnnotationValue> at =
                MoreAnnotations.getValue(ASTHelpers.getAnnotationMirror(inject), "at");
        if (at.isEmpty()) {
            return false;
        }
        List<AnnotationMirror> points = MoreAnnotations.asAnnotations(at.get()).toList();
        return !points.isEmpty() && points.stream()
                .allMatch(point -> MoreAnnotations.getStringValue(point, "value").orElse("").equals("HEAD"));
    }

    private static @Nullable Symbol callbackParameter(MethodTree tree) {
        Symbol found = null;
        for (VariableTree parameter : tree.getParameters()) {
            Symbol symbol = ASTHelpers.getSymbol(parameter);
            if (MixinTrees.isType(symbol.type, MixinNames.CALLBACK_INFO)
                    || MixinTrees.isType(symbol.type, MixinNames.CALLBACK_INFO_RETURNABLE)) {
                found = symbol;
            }
        }
        return found;
    }

    private static boolean alwaysCancels(List<? extends StatementTree> statements, Symbol callback) {
        for (StatementTree statement : statements) {
            if (alwaysCancels(statement, callback)) {
                return true;
            }
            if (canExit(statement)) {
                return false;
            }
        }
        return false;
    }

    private static boolean alwaysCancels(StatementTree statement, Symbol callback) {
        if (statement instanceof ExpressionStatementTree expression) {
            return cancels(expression.getExpression(), callback);
        }
        if (statement instanceof BlockTree block) {
            return alwaysCancels(block.getStatements(), callback);
        }
        if (statement instanceof IfTree branch) {
            return branch.getElseStatement() != null
                    && alwaysCancels(branch.getThenStatement(), callback)
                    && alwaysCancels(branch.getElseStatement(), callback);
        }
        if (statement instanceof SynchronizedTree synchronizedTree) {
            return alwaysCancels(synchronizedTree.getBlock(), callback);
        }
        if (statement instanceof TryTree tryTree) {
            return alwaysCancels(tryTree.getBlock(), callback)
                    && tryTree.getCatches().stream().allMatch(c -> alwaysCancels(c.getBlock(), callback));
        }
        return false;
    }

    private static boolean cancels(ExpressionTree expression, Symbol callback) {
        if (expression instanceof MethodInvocationTree invocation
                && invocation.getMethodSelect() instanceof MemberSelectTree select
                && select.getExpression() instanceof IdentifierTree receiver
                && callback.equals(ASTHelpers.getSymbol(receiver))) {
            String name = select.getIdentifier().toString();
            return name.equals("cancel") || name.equals("setReturnValue");
        }
        return false;
    }

    private static boolean canExit(StatementTree statement) {
        Boolean found = new TreeScanner<Boolean, Void>() {
            @Override
            public Boolean visitReturn(ReturnTree node, Void unused) {
                return true;
            }

            @Override
            public Boolean visitThrow(ThrowTree node, Void unused) {
                return true;
            }

            @Override
            public Boolean visitBreak(BreakTree node, Void unused) {
                return true;
            }

            @Override
            public Boolean visitContinue(ContinueTree node, Void unused) {
                return true;
            }

            @Override
            public Boolean visitYield(YieldTree node, Void unused) {
                return true;
            }

            @Override
            public Boolean visitLambdaExpression(LambdaExpressionTree node, Void unused) {
                return false;
            }

            @Override
            public Boolean visitClass(ClassTree node, Void unused) {
                return false;
            }

            @Override
            public Boolean reduce(Boolean first, Boolean second) {
                return Boolean.TRUE.equals(first) || Boolean.TRUE.equals(second);
            }
        }.scan(statement, null);
        return Boolean.TRUE.equals(found);
    }
}
