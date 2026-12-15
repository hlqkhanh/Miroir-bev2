import com.github.javaparser.*;
import com.github.javaparser.ast.expr.*;
import com.github.javaparser.ast.body.*;
import com.github.javaparser.ast.stmt.*;
import java.nio.file.*;
public class FixTransactionReturns {
    public static void main(String[] args) throws Exception {
        StaticJavaParser.getParserConfiguration().setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21);
        try(var paths = Files.walk(Path.of("miroir-application/src/main/java"))) {
            for(var path: paths.filter(p->p.toString().endsWith(".java")).toList()) {
                var u=StaticJavaParser.parse(path); var before=u.toString();
                for(var ret:u.findAll(ReturnStmt.class)) {
                    var lambda=ret.findAncestor(LambdaExpr.class);
                    if(lambda.isPresent() && lambda.get().getParentNode().orElse(null) instanceof MethodCallExpr call && call.getNameAsString().equals("translate") && ret.getExpression().isEmpty()) ret.setExpression(new NullLiteralExpr());
                    if(lambda.isEmpty() && ret.getExpression().map(Expression::isNullLiteralExpr).orElse(false) && ret.findAncestor(MethodDeclaration.class).map(m->m.getType().isVoidType()).orElse(false)) ret.removeExpression();
                }
                if(!before.equals(u.toString())) Files.writeString(path,u.toString());
            }
        }
    }
}
