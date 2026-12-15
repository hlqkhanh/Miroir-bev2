import com.github.javaparser.*;
import com.github.javaparser.ast.*;
import com.github.javaparser.ast.body.*;
import com.github.javaparser.ast.expr.*;
import com.github.javaparser.ast.stmt.*;
import java.nio.file.*;
import java.util.*;

public class ExtractWorkflowTransactions {
    static final Path APP=Path.of("miroir-application/src/main/java/com/miroir/application");
    static final Map<String,String> additions=new LinkedHashMap<>();
    static CompilationUnit read(String path)throws Exception{return StaticJavaParser.parse(APP.resolve(path+".java"));}
    static boolean tx(MethodCallExpr c){return c.getNameAsString().equals("transaction")&&c.getScope().map(Object::toString).orElse("").equals("work");}
    static List<MethodCallExpr> transactions(Node node){return node.findAll(MethodCallExpr.class).stream().filter(ExtractWorkflowTransactions::tx).toList();}
    static CompilationUnit helper(CompilationUnit owner,String name,String...fields){
        var u=new CompilationUnit(); u.setPackageDeclaration(owner.getPackageDeclaration().orElseThrow().getNameAsString());
        owner.getImports().forEach(i->u.addImport(i.clone()));
        var c=u.addClass(name,Modifier.Keyword.PUBLIC); var ctor=c.addConstructor(Modifier.Keyword.PUBLIC);
        var original=owner.getPrimaryType().orElseThrow().asClassOrInterfaceDeclaration();
        for(String field:fields){var declaration=original.getFields().stream().filter(f->f.getVariables().stream().anyMatch(v->v.getNameAsString().equals(field))).findFirst().orElseThrow();
            c.addMember(declaration.clone()); ctor.addParameter(declaration.getElementType().clone(),field);ctor.getBody().addStatement("this."+field+"="+field+";");}
        var oc=original.getConstructors().getFirst();String variable=Character.toLowerCase(name.charAt(0))+name.substring(1);
        original.addField(name,variable,Modifier.Keyword.PRIVATE,Modifier.Keyword.FINAL);oc.addParameter(name,variable);oc.getBody().addStatement("this."+variable+"="+variable+";");
        additions.put(original.getNameAsString(),u.getPackageDeclaration().orElseThrow().getNameAsString()+"."+name);
        return u;
    }
    static MethodDeclaration method(CompilationUnit u,String signature,BlockStmt body){
        var m=StaticJavaParser.parseMethodDeclaration(signature+" {}");m.setBody(body);m.addAnnotation(StaticJavaParser.parseAnnotation("@org.springframework.transaction.annotation.Transactional(transactionManager=\"mongoTransactionManager\")"));u.getTypes().get(0).asClassOrInterfaceDeclaration().addMember(m);return m;
    }
    static BlockStmt body(MethodCallExpr call,boolean isVoid){var b=call.getArgument(0).asLambdaExpr().getBody().asBlockStmt().clone();if(isVoid)for(var r:b.findAll(ReturnStmt.class))if(r.findAncestor(LambdaExpr.class).isEmpty()&&r.getExpression().map(Expression::isNullLiteralExpr).orElse(false))r.removeExpression();return b;}
    static void save(String path,CompilationUnit owner,CompilationUnit helper)throws Exception{Files.writeString(APP.resolve(path+".java"),owner.toString());String name=helper.getTypes().get(0).getNameAsString();Files.writeString(APP.resolve(path.substring(0,path.lastIndexOf('/')+1)+name+".java"),helper.toString());}
    public static void main(String[] args)throws Exception{
        StaticJavaParser.getParserConfiguration().setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21);
        {
            var u=read("catalog/ProductImportSupport");var c=u.getClassByName("ProductImportSupport").orElseThrow();var helper=helper(u,"ImportProductRowUseCase","productCommands","embeddings");
            var persist=c.getMethodsByName("persistProduct").getFirst();method(helper,"public java.util.Map<String,Object> execute(String id,String shop,java.util.Map<String,Object> fields,boolean create)",body(transactions(persist).getFirst(),false));
            persist.setBody(StaticJavaParser.parseBlock("{return importProductRowUseCase.execute(id,shop,fields,create);}"));save("catalog/ProductImportSupport",u,helper);
        }
        {
            var u=read("commerce/OrderSupport");var c=u.getClassByName("OrderSupport").orElseThrow();var helper=helper(u,"ExpireAndNotifyOrderUseCase","commands","notifications");
            var expire=c.getMethodsByName("expire").getFirst();var call=transactions(expire).getFirst();method(helper,"public void execute(String candidate)",body(call,true));call.replace(StaticJavaParser.parseExpression("expireAndNotifyOrderUseCase.execute(candidate)"));save("commerce/OrderSupport",u,helper);
        }
        {
            var u=read("billing/PaymentSupport");var c=u.getClassByName("PaymentSupport").orElseThrow();var helper=helper(u,"ActivateInvoicePaymentUseCase","billing","commands");
            var activate=c.getMethodsByName("activate").getFirst();var call=transactions(activate).getFirst();var b=body(call,true);
            String source=b.toString().replace("text(invoiceOrder, \"invoiceId\")","invoiceId").replace("number(invoiceOrder.get(\"orderCode\"))","orderCode").replace("text(invoiceOrder, \"id\")","paymentId");
            method(helper,"public void execute(String invoiceId,long orderCode,String paymentId,java.util.Map<String,Object> raw)",StaticJavaParser.parseBlock(source));
            call.replace(StaticJavaParser.parseExpression("activateInvoicePaymentUseCase.execute(text(order,\"invoiceId\"),number(order.get(\"orderCode\")),text(order,\"id\"),raw)"));save("billing/PaymentSupport",u,helper);
        }
        {
            var u=read("identity/usecase/DeleteShopOwnerAccountUseCase");var c=u.getClassByName("DeleteShopOwnerAccountUseCase").orElseThrow();var helper=helper(u,"CloseShopOwnerAccountUseCase","accounts","maintenance","mediaJobs","security");
            var execute=c.getMethodsByName("execute").getFirst();var call=transactions(execute).getFirst();method(helper,"public java.util.List<String> execute(String email,String password)",body(call,false));call.replace(StaticJavaParser.parseExpression("closeShopOwnerAccountUseCase.execute(email,password)"));save("identity/usecase/DeleteShopOwnerAccountUseCase",u,helper);
        }
        {
            var u=read("billing/usecase/RunBillingWorkerUseCase");var c=u.getClassByName("RunBillingWorkerUseCase").orElseThrow();var helper=helper(u,"BillingMaintenanceTransactions","billing","notifications");
            var execute=c.getMethodsByName("execute").getFirst();var calls=transactions(execute);
            method(helper,"public void remind(String id,java.util.Date now)",body(calls.get(0),true));calls.get(0).replace(StaticJavaParser.parseExpression("billingMaintenanceTransactions.remind(id,now)"));
            method(helper,"public void overdue(String id,java.util.Date now)",body(calls.get(1),true));calls.get(1).replace(StaticJavaParser.parseExpression("billingMaintenanceTransactions.overdue(id,now)"));
            method(helper,"public void invoice(String owner,java.util.Date now,java.util.List<String> cycleIds)",StaticJavaParser.parseBlock("{billing.invoice(owner,null,now,cycleIds);}"));calls.get(2).replace(StaticJavaParser.parseExpression("billingMaintenanceTransactions.invoice(owner,now,pending.cycleIds())"));save("billing/usecase/RunBillingWorkerUseCase",u,helper);
        }
        var configPath=Path.of("miroir-start/src/main/java/com/miroir/config/WorkflowTransactionsConfig.java");var config=StaticJavaParser.parse("package com.miroir.config; @org.springframework.context.annotation.Configuration public class WorkflowTransactionsConfig {}");var cc=config.getClassByName("WorkflowTransactionsConfig").orElseThrow();
        for(String type:additions.values()){
            var path=Path.of("miroir-application/src/main/java",type.replace('.','/')+".java");var u=StaticJavaParser.parse(path);var c=u.getTypes().get(0).asClassOrInterfaceDeclaration();var ctor=c.getConstructors().getFirst();
            var m=cc.addMethod(Character.toLowerCase(c.getNameAsString().charAt(0))+c.getNameAsString().substring(1),Modifier.Keyword.PUBLIC).setType(type).addAnnotation("org.springframework.context.annotation.Bean");var create=new ObjectCreationExpr().setType(type);
            for(var p:ctor.getParameters()){String t=p.getTypeAsString();if(!t.contains(".")){for(var i:u.getImports())if(!i.isAsterisk()&&i.getNameAsString().endsWith("."+t))t=i.getNameAsString();if(!t.contains("."))t=u.getPackageDeclaration().orElseThrow().getNameAsString()+"."+t;}m.addParameter(t,p.getNameAsString());create.addArgument(p.getNameAsString());}m.setBody(new BlockStmt().addStatement(new ReturnStmt(create)));
        }
        Files.writeString(configPath,config.toString());
        try(var files=Files.walk(Path.of("miroir-start/src/main/java/com/miroir/config"))){for(var p:files.filter(p->p.toString().endsWith(".java")).toList()){var u=StaticJavaParser.parse(p);String before=u.toString();for(var create:u.findAll(ObjectCreationExpr.class)){var type=additions.get(create.getType().getNameAsString());if(type==null)continue;String variable=Character.toLowerCase(type.substring(type.lastIndexOf('.')+1).charAt(0))+type.substring(type.lastIndexOf('.')+2);var m=create.findAncestor(MethodDeclaration.class).orElseThrow();m.addParameter(type,variable);create.addArgument(variable);}if(!before.equals(u.toString()))Files.writeString(p,u.toString());}}
    }
}
