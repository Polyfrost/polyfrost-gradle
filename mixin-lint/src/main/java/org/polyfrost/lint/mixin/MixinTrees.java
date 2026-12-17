package org.polyfrost.lint.mixin;

import com.google.errorprone.BugPattern.SeverityLevel;
import com.google.errorprone.VisitorState;
import com.google.errorprone.bugpatterns.BugChecker;
import com.google.errorprone.matchers.Description;
import com.google.errorprone.util.ASTHelpers;
import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.Tree;
import com.sun.tools.javac.code.Symbol;
import com.sun.tools.javac.code.Symbol.ClassSymbol;
import com.sun.tools.javac.code.Symbol.TypeSymbol;
import com.sun.tools.javac.code.Type;
import com.google.errorprone.util.MoreAnnotations;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.lang.model.type.TypeMirror;
import org.jspecify.annotations.Nullable;

public final class MixinTrees {
    private MixinTrees() {}

    public static @Nullable String qualifiedName(@Nullable Symbol symbol) {
        if (symbol instanceof TypeSymbol type && !type.type.isErroneous()) {
            return type.getQualifiedName().toString();
        }
        return null;
    }

    public static @Nullable String annotationName(AnnotationTree annotation) {
        return qualifiedName(ASTHelpers.getSymbol(annotation.getAnnotationType()));
    }

    public static @Nullable AnnotationTree annotation(Tree tree, String name) {
        for (AnnotationTree annotation : ASTHelpers.getAnnotations(tree)) {
            if (name.equals(annotationName(annotation))) {
                return annotation;
            }
        }
        return null;
    }

    public static boolean hasAnnotation(Tree tree, String name) {
        return annotation(tree, name) != null;
    }

    public static boolean isInjector(Tree tree) {
        for (AnnotationTree annotation : ASTHelpers.getAnnotations(tree)) {
            String name = annotationName(annotation);
            if (name != null && isInjectorName(name)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isInjectorName(String name) {
        return MixinNames.INJECTORS.contains(name)
                || name.startsWith(MixinNames.MIXINEXTRAS_INJECTOR_PACKAGE + ".");
    }

    public static boolean isSugar(Tree tree) {
        for (AnnotationTree annotation : ASTHelpers.getAnnotations(tree)) {
            String name = annotationName(annotation);
            if (name != null && MixinNames.SUGAR.contains(name)) {
                return true;
            }
        }
        return false;
    }

    public static Map<String, ExpressionTree> arguments(AnnotationTree annotation) {
        Map<String, ExpressionTree> arguments = new LinkedHashMap<>();
        for (ExpressionTree argument : annotation.getArguments()) {
            if (argument instanceof AssignmentTree assignment
                    && assignment.getVariable() instanceof IdentifierTree name) {
                arguments.put(name.getName().toString(), assignment.getExpression());
            } else {
                arguments.put("value", argument);
            }
        }
        return arguments;
    }

    public static @Nullable ExpressionTree argumentTree(AnnotationTree annotation, String name) {
        for (ExpressionTree argument : annotation.getArguments()) {
            if (argument instanceof AssignmentTree assignment
                    && assignment.getVariable() instanceof IdentifierTree id
                    && id.getName().contentEquals(name)) {
                return assignment;
            }
            if (!(argument instanceof AssignmentTree) && name.equals("value")) {
                return argument;
            }
        }
        return null;
    }

    public static boolean isMixin(@Nullable Symbol symbol, VisitorState state) {
        return symbol instanceof ClassSymbol && ASTHelpers.hasAnnotation(symbol, MixinNames.MIXIN, state);
    }

    public static @Nullable ClassSymbol mixinOwner(@Nullable Symbol member, VisitorState state) {
        if (member == null) {
            return null;
        }
        Symbol owner = member.owner;
        return owner instanceof ClassSymbol classSymbol && isMixin(classSymbol, state) ? classSymbol : null;
    }

    /**
     * A class a mixin targets, by binary name, with its symbol when the compile classpath has it.
     */
    public record MixinTarget(String name, @Nullable ClassSymbol symbol) {
        public boolean isVanilla() {
            return name.startsWith("net.minecraft.") || name.startsWith("com.mojang.");
        }
    }

    public static List<MixinTarget> targets(Symbol mixin, VisitorState state) {
        List<MixinTarget> targets = new ArrayList<>();
        MoreAnnotations.getAnnotation(mixin, MixinNames.MIXIN).ifPresent(annotation -> {
            for (TypeMirror type : MoreAnnotations.getTypes(annotation, "value")) {
                if (type instanceof Type javacType
                        && !javacType.isErroneous()
                        && javacType.tsym instanceof ClassSymbol symbol) {
                    targets.add(new MixinTarget(symbol.flatName().toString(), symbol));
                }
            }
            for (String name : MoreAnnotations.getStrings(annotation, "targets")) {
                String binary = name.replace('/', '.');
                Symbol symbol = state.getSymbolFromString(binary);
                targets.add(new MixinTarget(binary, symbol instanceof ClassSymbol classSymbol ? classSymbol : null));
            }
        });
        return targets;
    }

    public static boolean isType(@Nullable Type type, String name) {
        return type != null && !type.isErroneous() && name.equals(qualifiedName(type.tsym));
    }

    public static boolean hasPrefix(CharSequence name, String modId) {
        String prefix = prefix(modId);
        String text = name.toString();
        return text.length() > prefix.length()
                && text.substring(0, prefix.length()).toLowerCase(Locale.ROOT).equals(prefix.toLowerCase(Locale.ROOT));
    }

    public static String prefix(String modId) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < modId.length(); i++) {
            char c = modId.charAt(i);
            builder.append(Character.isJavaIdentifierPart(c) && c != '$' ? c : '_');
        }
        return builder.append('$').toString();
    }

    public static Description.Builder softSeverity(Description.Builder builder, BugChecker checker, VisitorState state) {
        SeverityLevel configured = state.severityMap().get(checker.canonicalName());
        if (configured == null || configured == SeverityLevel.ERROR) {
            builder.overrideSeverity(SeverityLevel.WARNING);
        }
        return builder;
    }
}
