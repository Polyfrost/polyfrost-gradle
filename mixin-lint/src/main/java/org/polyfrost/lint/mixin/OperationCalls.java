package org.polyfrost.lint.mixin;

import com.google.errorprone.util.ASTHelpers;
import com.sun.source.tree.BinaryTree;
import com.sun.source.tree.BlockTree;
import com.sun.source.tree.BreakTree;
import com.sun.source.tree.CaseTree;
import com.sun.source.tree.CatchTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.ConditionalExpressionTree;
import com.sun.source.tree.ContinueTree;
import com.sun.source.tree.DefaultCaseLabelTree;
import com.sun.source.tree.DoWhileLoopTree;
import com.sun.source.tree.EnhancedForLoopTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.ForLoopTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.IfTree;
import com.sun.source.tree.LabeledStatementTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.ReturnTree;
import com.sun.source.tree.SwitchExpressionTree;
import com.sun.source.tree.SwitchTree;
import com.sun.source.tree.ThrowTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.TryTree;
import com.sun.source.tree.WhileLoopTree;
import com.sun.source.tree.YieldTree;
import com.sun.source.util.TreeScanner;
import com.sun.tools.javac.code.Symbol;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import javax.lang.model.element.Name;
import org.jspecify.annotations.Nullable;

final class OperationCalls extends TreeScanner<Void, Void> {
    static final int NONE = 0;
    static final int ZERO = 1;
    static final int ONE = 2;
    static final int MANY = 4;

    private final Symbol operation;
    private final Deque<Jump> jumps = new ArrayDeque<>();
    private final Deque<Finally> finallies = new ArrayDeque<>();
    private final List<MethodInvocationTree> calls = new ArrayList<>();
    private final Set<MethodInvocationTree> loopCalls = new LinkedHashSet<>();
    private int state = ZERO;
    private int exits = NONE;
    private int returns = NONE;
    private boolean afterFailedCall;
    private boolean escaped;
    private @Nullable MethodInvocationTree firstCall;
    private @Nullable MethodInvocationTree repeatedCall;
    private @Nullable Name pendingLabel;

    OperationCalls(Symbol operation) {
        this.operation = operation;
    }

    static OperationCalls analyze(Symbol operation, Tree body) {
        OperationCalls calls = new OperationCalls(operation);
        calls.scan(body, null);
        calls.returns |= calls.exit(calls.state);
        return calls;
    }

    boolean escaped() {
        return escaped;
    }

    boolean neverCalls() {
        return (exits & (ONE | MANY)) == 0;
    }

    boolean canReturnWithoutCall() {
        return (returns & ZERO) != 0;
    }

    List<MethodInvocationTree> calls() {
        return calls;
    }

    int callCount() {
        return calls.size();
    }

    @Nullable MethodInvocationTree firstCall() {
        return firstCall;
    }

    @Nullable MethodInvocationTree repeatedCall() {
        return repeatedCall;
    }

    Set<MethodInvocationTree> loopCalls() {
        return loopCalls;
    }

    private void endLoop(int start, int backEdge) {
        if ((backEdge & (ONE | MANY)) != 0) {
            loopCalls.addAll(calls.subList(start, calls.size()));
        }
    }

    private static int add(int counts, int added) {
        int result = NONE;
        for (int a = 0; a < 3; a++) {
            if ((counts & (1 << a)) == 0) {
                continue;
            }
            for (int b = 0; b < 3; b++) {
                if ((added & (1 << b)) != 0) {
                    result |= 1 << Math.min(2, a + b);
                }
            }
        }
        return result;
    }

    private static boolean overlaps(int counts, int added) {
        return (counts & (ONE | MANY)) != 0 && (added & (ONE | MANY)) != 0;
    }

    private int exit(int counts) {
        int result = counts;
        for (Finally block : finallies) {
            if (overlaps(result, block.counts) && repeatedCall == null) {
                repeatedCall = block.firstCall;
            }
            result = add(result, block.counts);
        }
        exits |= result;
        return result;
    }

    private boolean isOperation(@Nullable Tree tree) {
        return tree instanceof IdentifierTree identifier && operation.equals(ASTHelpers.getSymbol(identifier));
    }

    private boolean references(@Nullable Tree tree) {
        if (tree == null) {
            return false;
        }
        Boolean found = new TreeScanner<Boolean, Void>() {
            @Override
            public Boolean visitIdentifier(IdentifierTree node, Void unused) {
                return operation.equals(ASTHelpers.getSymbol(node));
            }

            @Override
            public Boolean reduce(Boolean first, Boolean second) {
                return Boolean.TRUE.equals(first) || Boolean.TRUE.equals(second);
            }
        }.scan(tree, null);
        return Boolean.TRUE.equals(found);
    }

    private Jump push(Tree tree, boolean loop, boolean switchExpression) {
        Jump jump = new Jump(tree, pendingLabel, loop, switchExpression);
        pendingLabel = null;
        jumps.push(jump);
        return jump;
    }

    private @Nullable Jump target(@Nullable Name label, boolean continueJump, boolean yield) {
        Iterator<Jump> iterator = jumps.iterator();
        while (iterator.hasNext()) {
            Jump jump = iterator.next();
            if (yield) {
                if (jump.switchExpression) {
                    return jump;
                }
                continue;
            }
            if (jump.switchExpression) {
                return null;
            }
            if (label != null) {
                if (label.equals(jump.label)) {
                    return jump;
                }
                continue;
            }
            if (jump.loop || (!continueJump && jump.tree instanceof SwitchTree)) {
                return jump;
            }
        }
        return null;
    }

    private static boolean alwaysTrue(@Nullable ExpressionTree condition) {
        return condition == null || Boolean.TRUE.equals(ASTHelpers.constValue(condition, Boolean.class));
    }

    @Override
    public Void visitMethodInvocation(MethodInvocationTree node, Void unused) {
        if (node.getMethodSelect() instanceof MemberSelectTree select
                && select.getIdentifier().contentEquals("call")
                && isOperation(select.getExpression())) {
            scan(node.getArguments(), null);
            if (firstCall == null) {
                firstCall = node;
            }
            calls.add(node);
            if ((state & (ONE | MANY)) != 0 && repeatedCall == null) {
                repeatedCall = node;
            }
            state = add(state, ONE);
            return null;
        }
        return super.visitMethodInvocation(node, unused);
    }

    @Override
    public Void visitIdentifier(IdentifierTree node, Void unused) {
        if (isOperation(node)) {
            escaped = true;
        }
        return null;
    }

    @Override
    public Void visitLambdaExpression(LambdaExpressionTree node, Void unused) {
        if (references(node)) {
            escaped = true;
        }
        return null;
    }

    @Override
    public Void visitClass(ClassTree node, Void unused) {
        if (references(node)) {
            escaped = true;
        }
        return null;
    }

    @Override
    public Void visitNewClass(NewClassTree node, Void unused) {
        scan(node.getEnclosingExpression(), null);
        scan(node.getArguments(), null);
        if (references(node.getClassBody())) {
            escaped = true;
        }
        return null;
    }

    @Override
    public Void visitIf(IfTree node, Void unused) {
        scan(node.getCondition(), null);
        int condition = state;
        scan(node.getThenStatement(), null);
        int then = state;
        state = condition;
        scan(node.getElseStatement(), null);
        state |= then;
        return null;
    }

    @Override
    public Void visitConditionalExpression(ConditionalExpressionTree node, Void unused) {
        scan(node.getCondition(), null);
        int condition = state;
        scan(node.getTrueExpression(), null);
        int whenTrue = state;
        state = condition;
        scan(node.getFalseExpression(), null);
        state |= whenTrue;
        return null;
    }

    @Override
    public Void visitBinary(BinaryTree node, Void unused) {
        if (node.getKind() == Tree.Kind.CONDITIONAL_AND || node.getKind() == Tree.Kind.CONDITIONAL_OR) {
            scan(node.getLeftOperand(), null);
            int left = state;
            scan(node.getRightOperand(), null);
            state |= left;
            return null;
        }
        return super.visitBinary(node, unused);
    }

    @Override
    public Void visitLabeledStatement(LabeledStatementTree node, Void unused) {
        Tree.Kind kind = node.getStatement().getKind();
        boolean loop = kind == Tree.Kind.WHILE_LOOP
                || kind == Tree.Kind.DO_WHILE_LOOP
                || kind == Tree.Kind.FOR_LOOP
                || kind == Tree.Kind.ENHANCED_FOR_LOOP;
        if (loop || kind == Tree.Kind.SWITCH) {
            pendingLabel = node.getLabel();
            scan(node.getStatement(), null);
            return null;
        }
        pendingLabel = node.getLabel();
        Jump jump = push(node, false, false);
        scan(node.getStatement(), null);
        jumps.pop();
        state |= jump.breaks;
        return null;
    }

    @Override
    public Void visitWhileLoop(WhileLoopTree node, Void unused) {
        int start = calls.size();
        Jump jump = push(node, true, false);
        scan(node.getCondition(), null);
        int condition = state;
        scan(node.getStatement(), null);
        int body = state | jump.continues;
        jumps.pop();
        endLoop(start, body);
        state = (alwaysTrue(node.getCondition()) ? NONE : condition | body) | jump.breaks;
        return null;
    }

    @Override
    public Void visitDoWhileLoop(DoWhileLoopTree node, Void unused) {
        int start = calls.size();
        Jump jump = push(node, true, false);
        scan(node.getStatement(), null);
        state |= jump.continues;
        scan(node.getCondition(), null);
        int condition = state;
        jumps.pop();
        endLoop(start, condition);
        state = (alwaysTrue(node.getCondition()) ? NONE : condition) | jump.breaks;
        return null;
    }

    @Override
    public Void visitForLoop(ForLoopTree node, Void unused) {
        Name label = pendingLabel;
        pendingLabel = null;
        scan(node.getInitializer(), null);
        int start = calls.size();
        pendingLabel = label;
        Jump jump = push(node, true, false);
        scan(node.getCondition(), null);
        int condition = state;
        scan(node.getStatement(), null);
        state |= jump.continues;
        scan(node.getUpdate(), null);
        int body = state;
        jumps.pop();
        endLoop(start, body);
        state = (alwaysTrue(node.getCondition()) ? NONE : condition | body) | jump.breaks;
        return null;
    }

    @Override
    public Void visitEnhancedForLoop(EnhancedForLoopTree node, Void unused) {
        Name label = pendingLabel;
        pendingLabel = null;
        scan(node.getExpression(), null);
        int before = state;
        int start = calls.size();
        pendingLabel = label;
        Jump jump = push(node, true, false);
        scan(node.getStatement(), null);
        int body = state | jump.continues;
        jumps.pop();
        endLoop(start, body);
        state = before | body | jump.breaks;
        return null;
    }

    @Override
    public Void visitSwitch(SwitchTree node, Void unused) {
        Name label = pendingLabel;
        pendingLabel = null;
        scan(node.getExpression(), null);
        int selector = state;
        pendingLabel = label;
        Jump jump = push(node, false, false);
        int fallthrough = NONE;
        boolean exhaustive = false;
        for (CaseTree caseTree : node.getCases()) {
            exhaustive |= isDefault(caseTree);
            if (caseTree.getCaseKind() == CaseTree.CaseKind.RULE) {
                state = selector;
                scan(caseTree.getBody(), null);
                jump.breaks |= state;
                fallthrough = NONE;
            } else {
                state = selector | fallthrough;
                scan(caseTree.getStatements(), null);
                fallthrough = state;
            }
        }
        jumps.pop();
        state = jump.breaks | fallthrough | (exhaustive ? NONE : selector);
        return null;
    }

    @Override
    public Void visitSwitchExpression(SwitchExpressionTree node, Void unused) {
        scan(node.getExpression(), null);
        int selector = state;
        Jump jump = push(node, false, true);
        int fallthrough = NONE;
        for (CaseTree caseTree : node.getCases()) {
            if (caseTree.getCaseKind() == CaseTree.CaseKind.RULE) {
                state = selector;
                scan(caseTree.getBody(), null);
                if (caseTree.getBody() instanceof ExpressionTree) {
                    jump.breaks |= state;
                }
            } else {
                state = selector | fallthrough;
                scan(caseTree.getStatements(), null);
                fallthrough = state;
            }
        }
        jumps.pop();
        state = jump.breaks;
        return null;
    }

    private static boolean isDefault(CaseTree caseTree) {
        return caseTree.getLabels().stream().anyMatch(label -> label instanceof DefaultCaseLabelTree);
    }

    @Override
    public Void visitYield(YieldTree node, Void unused) {
        scan(node.getValue(), null);
        Jump jump = target(null, false, true);
        if (jump != null) {
            jump.breaks |= state;
        }
        state = NONE;
        return null;
    }

    @Override
    public Void visitBreak(BreakTree node, Void unused) {
        Jump jump = target(node.getLabel(), false, false);
        if (jump != null) {
            jump.breaks |= state;
        }
        state = NONE;
        return null;
    }

    @Override
    public Void visitContinue(ContinueTree node, Void unused) {
        Jump jump = target(node.getLabel(), true, false);
        if (jump != null) {
            jump.continues |= state;
        }
        state = NONE;
        return null;
    }

    @Override
    public Void visitReturn(ReturnTree node, Void unused) {
        scan(node.getExpression(), null);
        int result = exit(state);
        if (!afterFailedCall) {
            returns |= result;
        }
        state = NONE;
        return null;
    }

    @Override
    public Void visitThrow(ThrowTree node, Void unused) {
        scan(node.getExpression(), null);
        exit(state);
        state = NONE;
        return null;
    }

    @Override
    public Void visitTry(TryTree node, Void unused) {
        Finally block = null;
        if (node.getFinallyBlock() != null) {
            OperationCalls inner = new OperationCalls(operation);
            inner.scan(node.getFinallyBlock(), null);
            escaped |= inner.escaped;
            calls.addAll(inner.calls);
            loopCalls.addAll(inner.loopCalls);
            if (repeatedCall == null) {
                repeatedCall = inner.repeatedCall;
            }
            if (firstCall == null) {
                firstCall = inner.firstCall;
            }
            block = new Finally(inner.state, inner.firstCall);
            finallies.push(block);
        }
        scan(node.getResources(), null);
        int before = state;
        int start = calls.size();
        scan(node.getBlock(), null);
        int out = state;
        int handlerEntry = before | out;
        boolean outer = afterFailedCall;
        // the exception most likely comes from the original, so it did run
        boolean called = calls.size() > start;
        afterFailedCall |= called;
        for (CatchTree catchTree : node.getCatches()) {
            state = handlerEntry;
            scan(catchTree.getBlock(), null);
            out |= called && (state & ZERO) != 0 ? state & ~ZERO | ONE : state;
        }
        afterFailedCall = outer;
        if (block != null) {
            finallies.pop();
            if (overlaps(out, block.counts) && repeatedCall == null) {
                repeatedCall = block.firstCall;
            }
            out = add(out, block.counts);
        }
        state = out;
        return null;
    }

    @Override
    public Void visitBlock(BlockTree node, Void unused) {
        pendingLabel = null;
        return super.visitBlock(node, unused);
    }

    private static final class Jump {
        final Tree tree;
        final @Nullable Name label;
        final boolean loop;
        final boolean switchExpression;
        int breaks = NONE;
        int continues = NONE;

        Jump(Tree tree, @Nullable Name label, boolean loop, boolean switchExpression) {
            this.tree = tree;
            this.label = label;
            this.loop = loop;
            this.switchExpression = switchExpression;
        }
    }

    private record Finally(int counts, @Nullable MethodInvocationTree firstCall) {}
}
