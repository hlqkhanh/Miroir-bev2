import com.github.javaparser.*;
import com.github.javaparser.ast.*;
import com.github.javaparser.ast.body.*;
import com.github.javaparser.ast.expr.*;
import java.nio.file.*;
public class UpdatePaymentFixtures {
    public static void main(String[] args)throws Exception{
        StaticJavaParser.getParserConfiguration().setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21);
        var path=Path.of("miroir-infrastructure/src/test/java/com/miroir/infrastructure/mongo/RemainingDomainsMongoTest.java");var u=StaticJavaParser.parse(path);var c=u.getClassByName("RemainingDomainsMongoTest").orElseThrow();
        var fault=c.getMethodsByName("legacyPaymentSnapshotFailureRollsBackItsTypedCoreFields").getFirst();
        fault.getBody().orElseThrow().getStatements().removeIf(s->s.isExpressionStmt()&&s.asExpressionStmt().getExpression() instanceof VariableDeclarationExpr v&&v.getVariables().stream().anyMatch(item->item.getNameAsString().equals("broken")));
        for(var create:fault.findAll(ObjectCreationExpr.class))if(create.getType().getNameAsString().equals("MongoPaymentCheckoutRepository"))create.setArgument(0,StaticJavaParser.parseExpression("TestTransactions.rejectPlanSnapshots()"));
        for(var call:fault.findAll(MethodCallExpr.class))if(call.getNameAsString().equals("migrate"))call.setArgument(1,StaticJavaParser.parseExpression("new com.miroir.application.billing.model.PaymentPlanMigration(com.miroir.domain.billing.model.BillingOffer.defaults(\"STARTER_A\"),\"new\",0)"));
        var gateway=c.findAll(ClassOrInterfaceDeclaration.class).stream().filter(type->type.getNameAsString().equals("Gateway")).findFirst().orElseThrow();
        for(var field:gateway.getFields())if(field.getVariables().stream().anyMatch(v->v.getNameAsString().equals("request")))field.getVariable(0).setType("com.miroir.application.billing.model.PaymentLinkRequest");
        var create=gateway.getMethodsByName("create").getFirst();create.setType("com.miroir.application.billing.model.PaymentLinkResult");create.getParameter(0).setType("com.miroir.application.billing.model.PaymentLinkRequest");
        create.setBody(StaticJavaParser.parseBlock("{creates++;this.request=request;if(failCreate)throw new ApiFailure(503,\"Fake provider unavailable.\");var response=m(\"checkoutUrl\",\"https://payment.invalid/\"+request.orderCode(),\"paymentLinkId\",\"fake-link\");return new com.miroir.application.billing.model.PaymentLinkResult(text(response,\"checkoutUrl\"),\"fake-link\",true,true,response);}"));
        var get=gateway.getMethodsByName("get").getFirst();get.setType("com.miroir.application.billing.model.PaymentProviderStatus");get.setBody(StaticJavaParser.parseBlock("{return new com.miroir.application.billing.model.PaymentProviderStatus(status,paid,m(\"status\",status,\"amountPaid\",paid,\"amount\",request.amount()));}"));
        var legacy=c.getMethodsByName("legacyMigrationDoesNotDropTheAccountTypeDecoration").getFirst();
        var body=legacy.getBody().orElseThrow();
        while(body.getStatements().size()>1)body.getStatements().remove(1);
        body.addStatement("var migrated=billing(store).account(\"owner\");");
        body.addStatement("assertEquals(\"shop_owner\",migrated.accountType());");
        body.addStatement("assertEquals(\"GROWTH\",migrated.credits().planCode());");
        body.addStatement("assertDoesNotThrow(() -> payments(new Gateway()).create(migrated.id(),\"STARTER_A\",null));");
        Files.writeString(path,u.toString());
    }
}
