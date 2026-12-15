import com.github.javaparser.*;
import com.github.javaparser.ast.*;
import com.github.javaparser.ast.body.*;
import com.github.javaparser.ast.expr.*;
import java.nio.file.*;
import java.util.*;

/** Update local fixtures to constructor injection and real Spring transaction interception. */
public class MigrateTransactionFixtures {
    static final Map<String,ClassOrInterfaceDeclaration> classes=new HashMap<>();
    static final Set<String> transactional=new HashSet<>();
    static String simple(String name){return name.substring(name.lastIndexOf('.')+1);}
    static String fq(ClassOrInterfaceDeclaration c){return c.findCompilationUnit().orElseThrow().getPackageDeclaration().orElseThrow().getNameAsString()+"."+c.getNameAsString();}
    static Expression dependency(String type,Map<String,Expression> available,Expression store,int depth){
        String name=simple(type);
        if(available.containsKey(name))return available.get(name).clone();
        if(depth>12)throw new IllegalStateException("Dependency cycle "+name);
        var repositories=Map.ofEntries(
            Map.entry("InventoryRepository","inventory.MongoInventoryRepository"),Map.entry("ProductRepository","catalog.MongoProductRepository"),Map.entry("ProductDetailsPort","catalog.MongoProductRepository"),Map.entry("ProductEmbeddingPort","catalog.MongoProductRepository"),
            Map.entry("ResetChallengeRepository","identity.MongoResetChallengeRepository"),Map.entry("SubscriptionRepository","billing.MongoSubscriptionRepository"),Map.entry("LegacySubscriptionRepository","billing.MongoSubscriptionRepository"),
            Map.entry("BillingCycleRepository","billing.MongoBillingRepository"),Map.entry("TryOnTaskRepository","billing.MongoBillingRepository"),Map.entry("BillingLedgerRepository","billing.MongoBillingRepository"),Map.entry("BillingInvoiceRepository","billing.MongoBillingRepository"),Map.entry("CommissionRepository","billing.MongoBillingRepository"),
            Map.entry("ReadStore","$store"),Map.entry("Store","$store"));
        if(repositories.containsKey(name)){String suffix=repositories.get(name);return suffix.equals("$store")?store.clone():StaticJavaParser.parseExpression("new com.miroir.infrastructure.mongo."+suffix+"("+store+")");}
        if(name.equals("Predicate<String>"))return StaticJavaParser.parseExpression("shopId -> new com.miroir.application.catalog.CatalogSupport("+store+").eligibleShops().stream().anyMatch(shop -> java.util.Objects.equals(shopId,shop.get(\"id\")))");
        var c=classes.get(name);if(c==null)throw new IllegalStateException("No fixture dependency for "+type);
        var create=new ObjectCreationExpr().setType(fq(c));
        for(var p:c.getConstructors().getFirst().getParameters())create.addArgument(dependency(p.getTypeAsString(),available,store,depth+1));
        return create;
    }
    public static void main(String[] args)throws Exception{
        StaticJavaParser.getParserConfiguration().setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21);
        try(var files=Files.walk(Path.of("miroir-application/src/main/java"))){for(var p:files.filter(p->p.toString().endsWith(".java")).toList())for(var c:StaticJavaParser.parse(p).findAll(ClassOrInterfaceDeclaration.class)){classes.put(c.getNameAsString(),c);if(c.getMethods().stream().anyMatch(m->m.getAnnotations().stream().anyMatch(a->a.getNameAsString().endsWith("Transactional"))))transactional.add(c.getNameAsString());}}
        var folder=Path.of("miroir-infrastructure/src/test/java");try(var files=Files.walk(folder)){for(var p:files.filter(p->p.toString().endsWith(".java")).toList()){
            if(p.getFileName().toString().equals("TestTransactions.java"))continue;
            var u=StaticJavaParser.parse(p);String before=u.toString();
            for(var create:new ArrayList<>(u.findAll(ObjectCreationExpr.class))){
                String name=create.getType().getNameAsString();var c=classes.get(name);if(c==null||c.getConstructors().size()!=1)continue;
                if(name.equals("PasswordResetSupport")){
                    var a=create.getArguments();if(a.size()!=1){var resets=a.get(0).clone();var security=a.get(1).clone();var mail=a.get(2).clone();var ttl=a.get(3).clone();create.getArguments().clear();create.addArgument(StaticJavaParser.parseExpression("new com.miroir.application.identity.PasswordResetCommands(new com.miroir.application.identity.PasswordResetTransactions("+resets+","+security+","+ttl+"),"+mail+","+ttl+")"));}continue;
                }
                var parameters=c.getConstructors().getFirst().getParameters();if(create.getArguments().size()>=parameters.size())continue;
                var available=new HashMap<String,Expression>();Expression store=new NameExpr("store");
                for(int i=0;i<create.getArguments().size();i++){String type=simple(parameters.get(i).getTypeAsString());available.put(type,create.getArgument(i));if(type.equals("ReadStore")||type.equals("Store"))store=create.getArgument(i);}
                while(create.getArguments().size()<parameters.size()){var parameter=parameters.get(create.getArguments().size());create.addArgument(dependency(parameter.getTypeAsString(),available,store,0));}
            }
            // Children first, so nested dependencies are also actual transaction proxies.
            var creations=new ArrayList<>(u.findAll(ObjectCreationExpr.class));Collections.reverse(creations);
            for(var create:creations){String name=create.getType().getNameAsString();if(name.equals("MongoStore")){create.replace(new MethodCallExpr(new NameExpr("com.miroir.infrastructure.mongo.TestTransactions"),"fixture").addArgument(create.clone()));}
                else if(transactional.contains(name))create.replace(new MethodCallExpr(new NameExpr("com.miroir.infrastructure.mongo.TestTransactions"),"proxy").addArgument(create.clone()));}
            if(!before.equals(u.toString()))Files.writeString(p,u.toString());
        }}
    }
}
