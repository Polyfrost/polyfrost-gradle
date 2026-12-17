package org.polyfrost.lint.mixin;

import com.google.errorprone.BugPattern;
import com.google.errorprone.BugPattern.LinkType;
import com.google.errorprone.BugPattern.SeverityLevel;
import com.google.errorprone.VisitorState;
import com.google.errorprone.bugpatterns.BugChecker;
import com.google.errorprone.bugpatterns.BugChecker.MethodTreeMatcher;
import com.google.errorprone.fixes.SuggestedFix;
import com.google.errorprone.matchers.Description;
import com.google.errorprone.util.ASTHelpers;
import com.google.errorprone.util.SourceCodeEscapers;
import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.NewArrayTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreeScanner;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.AnnotationValue;
import javax.lang.model.element.ExecutableElement;
import org.jspecify.annotations.Nullable;
import org.polyfrost.lint.annotations.AllowInjector;

@BugPattern(
        summary = "@ModifyConstant does not chain with other mods. Use @ModifyExpressionValue with"
                + " @At(value = \"CONSTANT\", args = ...) instead.",
        severity = SeverityLevel.ERROR,
        linkType = LinkType.NONE,
        suppressionAnnotations = AllowInjector.ModifyConstant.class)
public final class NoModifyConstant extends BugChecker implements MethodTreeMatcher {
    static final String MESSAGE = "@ModifyConstant does not chain with other mods that change the same value. Use"
            + " @ModifyExpressionValue with @At(value = \"CONSTANT\", args = \"intValue=5\") instead (or floatValue,"
            + " longValue, doubleValue, stringValue, nullValue=true), and move the constant's ordinal and slice"
            + " onto the @At.";

    private static final Set<String> COPIED = Set.of("method", "slice", "remap", "require", "expect", "allow");
    private static final Set<String> VALUE_KINDS =
            Set.of("intValue", "floatValue", "longValue", "doubleValue", "stringValue", "nullValue");

    @Override
    public Description matchMethod(MethodTree tree, VisitorState state) {
        AnnotationTree modifyConstant = MixinTrees.annotation(tree, MixinNames.MODIFY_CONSTANT);
        if (modifyConstant == null) {
            return Description.NO_MATCH;
        }
        Description.Builder description = buildDescription(modifyConstant).setMessage(MESSAGE);
        SuggestedFix fix = fix(tree, modifyConstant, state);
        if (fix != null) {
            description.addFix(fix);
        }
        return description.build();
    }

    private static @Nullable SuggestedFix fix(MethodTree method, AnnotationTree modifyConstant, VisitorState state) {
        String replacement = replacement(method, modifyConstant, state);
        if (replacement == null) {
            return null;
        }
        SuggestedFix.Builder fix = SuggestedFix.builder()
                .replace(modifyConstant, replacement)
                .addImport(MixinNames.MODIFY_EXPRESSION_VALUE)
                .addImport(MixinNames.AT);
        Set<Tree> replaced = replacedAnnotations(state);
        if (!usedOutside(state, replaced, MixinNames.MODIFY_CONSTANT)) {
            fix.removeImport(MixinNames.MODIFY_CONSTANT);
        }
        if (!usedOutside(state, replaced, MixinNames.CONSTANT)) {
            fix.removeImport(MixinNames.CONSTANT);
        }
        return fix.build();
    }

    private static @Nullable String replacement(MethodTree method, AnnotationTree modifyConstant, VisitorState state) {
        List<? extends VariableTree> parameters = method.getParameters();
        if (parameters.isEmpty() || MixinTrees.isSugar(parameters.get(0))) {
            return null;
        }
        for (VariableTree parameter : parameters.subList(1, parameters.size())) {
            if (!MixinTrees.isSugar(parameter)) {
                return null;
            }
        }
        Map<String, ExpressionTree> arguments = MixinTrees.arguments(modifyConstant);
        if (!arguments.containsKey("method") || !arguments.containsKey("constant")) {
            return null;
        }
        for (String name : arguments.keySet()) {
            if (!COPIED.contains(name) && !name.equals("constant")) {
                return null;
            }
        }
        ExpressionTree constantTree = arguments.get("constant");
        List<? extends ExpressionTree> constantTrees = constantTree instanceof NewArrayTree array
                ? array.getInitializers()
                : List.of(constantTree);
        if (constantTrees == null || constantTrees.isEmpty()) {
            return null;
        }
        List<String> points = new ArrayList<>();
        for (ExpressionTree constant : constantTrees) {
            if (!(constant instanceof AnnotationTree constantAnnotation)) {
                return null;
            }
            String point = point(ASTHelpers.getAnnotationMirror(constantAnnotation));
            if (point == null) {
                return null;
            }
            points.add(point);
        }

        StringBuilder replacement = new StringBuilder("@ModifyExpressionValue(");
        replacement.append("method = ").append(state.getSourceForNode(arguments.get("method")));
        replacement.append(", at = ");
        replacement.append(points.size() == 1 ? points.get(0) : "{" + String.join(", ", points) + "}");
        for (Map.Entry<String, ExpressionTree> argument : arguments.entrySet()) {
            if (!argument.getKey().equals("method") && COPIED.contains(argument.getKey())) {
                replacement.append(", ").append(argument.getKey()).append(" = ")
                        .append(state.getSourceForNode(argument.getValue()));
            }
        }
        return replacement.append(")").toString();
    }

    private static @Nullable String point(AnnotationMirror constant) {
        String kind = null;
        String value = null;
        Integer ordinal = null;
        String slice = null;
        for (Map.Entry<? extends ExecutableElement, ? extends AnnotationValue> entry
                : constant.getElementValues().entrySet()) {
            String name = entry.getKey().getSimpleName().toString();
            Object raw = entry.getValue().getValue();
            if (VALUE_KINDS.contains(name)) {
                if (kind != null) {
                    return null;
                }
                kind = name;
                value = format(name, raw);
                if (value == null) {
                    return null;
                }
            } else if (name.equals("ordinal") && raw instanceof Integer number) {
                ordinal = number;
            } else if (name.equals("slice") && raw instanceof String id) {
                slice = id;
            } else {
                return null;
            }
        }
        if (kind == null) {
            return null;
        }
        StringBuilder at = new StringBuilder("@At(value = \"CONSTANT\", args = \"");
        at.append(SourceCodeEscapers.javaCharEscaper().escape(kind + "=" + value)).append('"');
        if (ordinal != null) {
            at.append(", ordinal = ").append(ordinal);
        }
        if (slice != null) {
            at.append(", slice = \"").append(SourceCodeEscapers.javaCharEscaper().escape(slice)).append('"');
        }
        return at.append(')').toString();
    }

    private static @Nullable String format(String kind, Object raw) {
        return switch (kind) {
            case "nullValue" -> Boolean.TRUE.equals(raw) ? "true" : null;
            case "intValue" -> raw instanceof Integer value ? Integer.toString(value) : null;
            case "floatValue" -> raw instanceof Float value ? Float.toString(value) : null;
            case "longValue" -> raw instanceof Long value ? Long.toString(value) : null;
            case "doubleValue" -> raw instanceof Double value ? Double.toString(value) : null;
            case "stringValue" -> raw instanceof String value ? value : null;
            default -> null;
        };
    }

    private static Set<Tree> replacedAnnotations(VisitorState state) {
        Set<Tree> replaced = new HashSet<>();
        new TreeScanner<Void, Void>() {
            @Override
            public Void visitMethod(MethodTree node, Void unused) {
                AnnotationTree annotation = MixinTrees.annotation(node, MixinNames.MODIFY_CONSTANT);
                if (annotation != null && replacement(node, annotation, state) != null) {
                    replaced.add(annotation);
                }
                return super.visitMethod(node, unused);
            }
        }.scan(state.getPath().getCompilationUnit().getTypeDecls(), null);
        return replaced;
    }

    private static boolean usedOutside(VisitorState state, Set<Tree> excluded, String name) {
        boolean[] used = {false};
        new TreeScanner<Void, Void>() {
            @Override
            public Void scan(Tree tree, Void unused) {
                if (used[0] || excluded.contains(tree)) {
                    return null;
                }
                return super.scan(tree, unused);
            }

            @Override
            public Void visitIdentifier(IdentifierTree node, Void unused) {
                if (name.equals(MixinTrees.qualifiedName(ASTHelpers.getSymbol(node)))) {
                    used[0] = true;
                }
                return null;
            }

            @Override
            public Void visitMemberSelect(MemberSelectTree node, Void unused) {
                if (name.equals(MixinTrees.qualifiedName(ASTHelpers.getSymbol(node)))) {
                    used[0] = true;
                    return null;
                }
                return super.visitMemberSelect(node, unused);
            }
        }.scan(state.getPath().getCompilationUnit().getTypeDecls(), null);
        return used[0];
    }
}
