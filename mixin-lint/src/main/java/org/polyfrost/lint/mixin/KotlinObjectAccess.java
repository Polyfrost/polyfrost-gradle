package org.polyfrost.lint.mixin;

import com.google.errorprone.BugPattern;
import com.google.errorprone.BugPattern.LinkType;
import com.google.errorprone.BugPattern.SeverityLevel;
import com.google.errorprone.VisitorState;
import com.google.errorprone.bugpatterns.BugChecker;
import com.google.errorprone.bugpatterns.BugChecker.MemberReferenceTreeMatcher;
import com.google.errorprone.bugpatterns.BugChecker.MemberSelectTreeMatcher;
import com.google.errorprone.fixes.SuggestedFix;
import com.google.errorprone.matchers.Description;
import com.google.errorprone.util.ASTHelpers;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.MemberReferenceTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.Tree;
import com.sun.tools.javac.code.Symbol;
import com.sun.tools.javac.code.Symbol.ClassSymbol;
import com.sun.tools.javac.code.Symbol.MethodSymbol;
import com.sun.tools.javac.code.Symbol.VarSymbol;
import java.beans.Introspector;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@BugPattern(
        summary = "Java reaches Kotlin objects and companion objects through static members, not INSTANCE or Companion.",
        severity = SeverityLevel.ERROR,
        linkType = LinkType.NONE)
public final class KotlinObjectAccess extends BugChecker implements MemberSelectTreeMatcher, MemberReferenceTreeMatcher {
    static final String REDUNDANT = "Use %1$s.%2$s, %2$s is static already.";
    static final String MISSING = "Add @JvmStatic to %s and use %s.%s here.";
    private static final String METADATA = "kotlin.Metadata";
    private static final Pattern ACCESSOR = Pattern.compile("(?:get|set)(\\p{Lu}.*)");

    @Override
    public Description matchMemberSelect(MemberSelectTree tree, VisitorState state) {
        return match(tree, tree.getExpression(), state);
    }

    @Override
    public Description matchMemberReference(MemberReferenceTree tree, VisitorState state) {
        return match(tree, tree.getQualifierExpression(), state);
    }

    private Description match(Tree tree, ExpressionTree receiver, VisitorState state) {
        if (!(ASTHelpers.getSymbol(receiver) instanceof VarSymbol field)
                || !field.isStatic()
                || !(field.owner instanceof ClassSymbol outer)
                || !(field.type.tsym instanceof ClassSymbol holder)
                || !ASTHelpers.hasAnnotation(holder, METADATA, state)) {
            return Description.NO_MATCH;
        }
        boolean companion = field.getSimpleName().contentEquals("Companion") && holder.owner == outer;
        if (!companion && !(field.getSimpleName().contentEquals("INSTANCE") && holder == outer)) {
            return Description.NO_MATCH;
        }
        Symbol member = ASTHelpers.getSymbol(tree);
        if (member == null || member.owner != holder) {
            return Description.NO_MATCH;
        }
        String name = member.getSimpleName().toString();
        if (member.isStatic() || companion && hasStaticTwin(outer, member, state)) {
            Description.Builder description = buildDescription(tree)
                    .setMessage(String.format(REDUNDANT, outer.getSimpleName(), name));
            if (receiver instanceof MemberSelectTree select) {
                description.addFix(SuggestedFix.replace(receiver, state.getSourceForNode(select.getExpression())));
            }
            return description.build();
        }
        if (!isFirstParty(holder)
                || !(member instanceof MethodSymbol method)
                || !ASTHelpers.findSuperMethods(method, state.getTypes()).isEmpty()) {
            return Description.NO_MATCH;
        }
        Matcher accessor = ACCESSOR.matcher(name);
        String declared = accessor.matches() ? Introspector.decapitalize(accessor.group(1)) : name;
        String owner = outer.getSimpleName() + (companion ? ".Companion" : "");
        return buildDescription(tree)
                .setMessage(String.format(MISSING, owner + "." + declared, outer.getSimpleName(), name))
                .build();
    }

    // @JvmStatic in a companion object leaves the member there and adds a static one to the class around it
    private static boolean hasStaticTwin(ClassSymbol outer, Symbol member, VisitorState state) {
        for (Symbol twin : outer.members().getSymbolsByName(member.getSimpleName(), Symbol::isStatic)) {
            if (state.getTypes().isSameType(twin.erasure(state.getTypes()), member.erasure(state.getTypes()))) {
                return true;
            }
        }
        return false;
    }

    // Gradle passes the output of the same build as directories, and everything else as jars
    private static boolean isFirstParty(ClassSymbol symbol) {
        return symbol.classfile != null && !"jar".equals(symbol.classfile.toUri().getScheme());
    }
}
