import com.github.javaparser.*;
import com.github.javaparser.ast.*;
import com.github.javaparser.ast.body.*;
import com.github.javaparser.ast.expr.*;
import java.nio.file.*;
import java.util.*;
public class TypeBillingFacade {
    public static void main(String[] args)throws Exception{
        StaticJavaParser.getParserConfiguration().setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21);
        var path=Path.of("miroir-application/src/main/java/com/miroir/application/billing/BillingSupport.java");var u=StaticJavaParser.parse(path);var c=u.getClassByName("BillingSupport").orElseThrow();
        c.addField("BillingQueries","queries",Modifier.Keyword.PRIVATE,Modifier.Keyword.FINAL);var ctor=c.getConstructors().getFirst();ctor.addParameter("BillingQueries","queries");ctor.getBody().addStatement("this.queries=queries;");
        c.getMethodsByName("plans").getFirst().setBody(StaticJavaParser.parseBlock("{return offers().stream().map(queries::planPresentation).toList();}"));
        c.getMethodsByName("plan").getFirst().setBody(StaticJavaParser.parseBlock("{return queries.planPresentation(offer(code));}"));
        c.addMember(StaticJavaParser.parseBodyDeclaration("""
            public List<com.miroir.domain.billing.model.BillingOffer> offers() {
                return List.of("STARTER_A","STARTER_B","GROWTH").stream().map(code -> {
                    var base=com.miroir.domain.billing.model.BillingOffer.defaults(code);
                    var override=queries.planOverride(code);
                    return base.override(override.name(),override.description(),override.features(),override.amount());
                }).toList();
            }
            """));
        c.addMember(StaticJavaParser.parseBodyDeclaration("public com.miroir.domain.billing.model.BillingOffer offer(String code) {String normalized=SubscriptionPolicy.normalize(code);return offers().stream().filter(offer->normalized.equals(offer.code())).findFirst().orElse(null);}"));
        c.addMember(StaticJavaParser.parseBodyDeclaration("""
            public com.miroir.application.billing.model.BillingAccount account(String ownerId) {
                var account=queries.account(ownerId).orElse(null);
                if(account==null)return null;
                if(!com.miroir.domain.billing.model.LegacySubscription.isLegacyPlan(account.credits().planCode()))return account;
                commands.migrateLegacy.execute(ownerId);
                return queries.account(ownerId).orElse(account);
            }
            """));
        c.addMember(StaticJavaParser.parseBodyDeclaration("public com.miroir.domain.billing.model.BillingQuote quote(com.miroir.application.billing.model.BillingAccount account,com.miroir.domain.billing.model.BillingOffer offer,boolean force,java.time.Instant now) {return com.miroir.domain.billing.model.BillingQuote.calculate(account.credits(),offer,force,now,java.time.Instant.now());}"));
        c.addMember(StaticJavaParser.parseBodyDeclaration("public Map<String,Object> quotePresentation(String ownerId,String code) {var offer=offer(code);require(offer!=null,404,\"Plan not found.\");return queries.quotePresentation(quote(account(ownerId),offer,false,java.time.Instant.now()));}"));
        var profile=c.getMethodsByName("profile").getFirst();profile.getParameters().clear();profile.addParameter("String","ownerId");profile.setBody(StaticJavaParser.parseBlock("{return queries.profilePresentation(account(ownerId));}"));
        c.getMethodsByName("invoices").getFirst().setBody(StaticJavaParser.parseBlock("{return queries.invoicePresentations(ownerId);}"));
        var activate=c.getMethodsByName("activate").getFirst();activate.setParameter(0,new Parameter(StaticJavaParser.parseType("String"),"paymentId"));
        for(var call:new ArrayList<>(activate.findAll(MethodCallExpr.class)))if(call.getNameAsString().equals("text")&&call.getArguments().size()==2&&call.getArgument(0).toString().equals("order"))call.replace(new NameExpr("paymentId"));
        c.getMethodsByName("assertTryOn").getFirst().setBody(StaticJavaParser.parseBlock("{var shop=queries.shop(shopId).filter(value->\"active\".equals(value.status())).orElse(null);require(shop!=null,403,\"Shop is inactive.\");var owner=account(shop.ownerId());commands.eligibility.execute(owner.id(),\"Shop Try-On is unavailable.\");}"));
        c.getMethodsByName("registerTask").getFirst().setBody(StaticJavaParser.parseBlock("{var shop=queries.shop(shopId).orElse(null);if(shop==null)return;var owner=account(shop.ownerId());commands.register.execute(taskId,shopId,productId,userId,owner.id());}"));
        Files.writeString(path,u.toString());
        for(String folder:List.of("miroir-start/src/main/java","miroir-infrastructure/src/test/java"))try(var files=Files.walk(Path.of(folder))){for(var p:files.filter(f->f.toString().endsWith(".java")).toList()){
            var unit=StaticJavaParser.parse(p);String before=unit.toString();boolean test=folder.contains("test");
            for(var creation:unit.findAll(ObjectCreationExpr.class))if(creation.getType().getNameAsString().equals("BillingSupport")){
                Expression query;
                if(test)query=new ObjectCreationExpr().setType("com.miroir.infrastructure.mongo.billing.MongoBillingQueries").addArgument(creation.getArgument(0).clone());
                else{var method=creation.findAncestor(MethodDeclaration.class).orElseThrow();method.addParameter("com.miroir.application.billing.BillingQueries","billingQueries");query=new NameExpr("billingQueries");}
                creation.addArgument(query);
            }
            if(test)for(var call:unit.findAll(MethodCallExpr.class))if(call.getNameAsString().equals("activate")&&call.getScope().map(Object::toString).orElse("").equals("billing"))call.setArgument(0,new MethodCallExpr("text").addArgument(call.getArgument(0).clone()).addArgument(new StringLiteralExpr("id")));
            if(!before.equals(unit.toString()))Files.writeString(p,unit.toString());
        }}
        var paymentPath=Path.of("miroir-application/src/main/java/com/miroir/application/billing/PaymentSupport.java");var payment=StaticJavaParser.parse(paymentPath);
        for(var call:payment.findAll(MethodCallExpr.class))if(call.getNameAsString().equals("activate")&&call.getScope().map(Object::toString).orElse("").equals("billing"))call.setArgument(0,new MethodCallExpr("text").addArgument(call.getArgument(0).clone()).addArgument(new StringLiteralExpr("id")));
        Files.writeString(paymentPath,payment.toString());
    }
}
