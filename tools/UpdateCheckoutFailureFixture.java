import com.github.javaparser.*;
import com.github.javaparser.ast.body.*;
import com.github.javaparser.ast.expr.*;
import java.nio.file.*;
public class UpdateCheckoutFailureFixture {
    public static void main(String[] args)throws Exception{
        StaticJavaParser.getParserConfiguration().setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21);
        var path=Path.of("miroir-infrastructure/src/test/java/com/miroir/infrastructure/mongo/CheckoutMongoTest.java");var unit=StaticJavaParser.parse(path);var c=unit.getClassByName("CheckoutMongoTest").orElseThrow();
        var workflow=c.getMethodsByName("workflow").getFirst();workflow.addParameter("org.springframework.data.mongodb.core.MongoTemplate","orderMongo");
        for(var create:workflow.findAll(ObjectCreationExpr.class))if(create.getType().getNameAsString().equals("MongoOrderRepository"))create.setArgument(0,new NameExpr("orderMongo"));
        c.addMember(StaticJavaParser.parseBodyDeclaration("private CheckoutUseCase workflow(Store storage) {return workflow(storage,TestTransactions.template());}"));
        var test=c.getMethodsByName("insertOrderFailureRollsBackStockClaimAndCheckoutBatch").getFirst();
        test.getBody().orElseThrow().getStatements().removeIf(s->s.isExpressionStmt()&&s.asExpressionStmt().getExpression() instanceof VariableDeclarationExpr declaration&&declaration.getVariables().stream().anyMatch(v->v.getNameAsString().equals("failing")));
        for(var call:test.findAll(MethodCallExpr.class))if(call.getNameAsString().equals("workflow")){call.getArguments().clear();call.addArgument("store");call.addArgument(StaticJavaParser.parseExpression("TestTransactions.rejectInserts(\"orders\")"));}
        Files.writeString(path,unit.toString());
    }
}
