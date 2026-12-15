import com.github.javaparser.*;
import com.github.javaparser.ast.*;
import com.github.javaparser.ast.body.*;
import com.github.javaparser.ast.expr.*;
import java.nio.file.*;
import java.util.*;
public class WireTypedPayments {
    public static void main(String[] args)throws Exception{
        StaticJavaParser.getParserConfiguration().setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21);
        var root=Path.of("miroir-application/src/main/java/com/miroir/application/billing/BillingSupport.java");var billing=StaticJavaParser.parse(root);var bc=billing.getClassByName("BillingSupport").orElseThrow();
        bc.getMethodsByName("legacy").forEach(Node::remove);bc.getFields().stream().filter(f->f.getElementType().toString().equals("ReadStore")).toList().forEach(Node::remove);
        var ctor=bc.getConstructors().getFirst();ctor.getParameters().remove(0);ctor.getBody().getStatements().removeIf(s->s.toString().equals("this.store = store;"));Files.writeString(root,billing.toString());
        var controllerPath=Path.of("miroir-controller/src/main/java/com/miroir/controller/billing/PaymentController.java");var controller=StaticJavaParser.parse(controllerPath);var cc=controller.getClassByName("PaymentController").orElseThrow();cc.getMethodsByName("billingAccount").forEach(Node::remove);
        for(var call:controller.findAll(MethodCallExpr.class))if(call.getNameAsString().equals("create")&&call.getScope().map(Object::toString).orElse("").equals("payments"))call.setArgument(0,StaticJavaParser.parseExpression("principal.id()"));Files.writeString(controllerPath,controller.toString());
        for(String folder:List.of("miroir-start/src/main/java","miroir-infrastructure/src/test/java"))try(var files=Files.walk(Path.of(folder))){for(var path:files.filter(p->p.toString().endsWith(".java")).toList()){
            var u=StaticJavaParser.parse(path);String before=u.toString();boolean test=folder.contains("test");
            for(var create:u.findAll(ObjectCreationExpr.class)){
                String name=create.getType().getNameAsString();
                if(name.equals("BillingSupport"))create.getArguments().remove(0);
                if(name.equals("PaymentSupport")){
                    Expression query;
                    if(test)query=StaticJavaParser.parseExpression("new com.miroir.infrastructure.mongo.billing.MongoPaymentQueries(com.miroir.infrastructure.mongo.TestTransactions.template())");
                    else{var method=create.findAncestor(MethodDeclaration.class).orElseThrow();method.addParameter("com.miroir.application.billing.PaymentQueries","paymentQueries");query=new NameExpr("paymentQueries");}
                    create.setArgument(0,query);
                }
                if(name.equals("MongoPaymentCheckoutRepository")){
                    Expression template;
                    if(test)template=StaticJavaParser.parseExpression("com.miroir.infrastructure.mongo.TestTransactions.template()");
                    else{var method=create.findAncestor(MethodDeclaration.class).orElseThrow();if(method.getParameters().stream().noneMatch(p->p.getNameAsString().equals("mongoTemplate")))method.addParameter("org.springframework.data.mongodb.core.MongoTemplate","mongoTemplate");template=new NameExpr("mongoTemplate");}
                    create.setArgument(0,template);
                }
            }
            if(test)for(var call:u.findAll(MethodCallExpr.class))if(call.getNameAsString().equals("create")&&call.getScope().map(Object::toString).orElse("").equals("payments")&&call.getArguments().size()==3)call.setArgument(0,new MethodCallExpr("text").addArgument(call.getArgument(0).clone()).addArgument(new StringLiteralExpr("id")));
            if(!before.equals(u.toString()))Files.writeString(path,u.toString());
        }}
    }
}
