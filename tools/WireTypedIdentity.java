import com.github.javaparser.*;
import com.github.javaparser.ast.*;
import com.github.javaparser.ast.body.*;
import com.github.javaparser.ast.expr.*;
import java.nio.file.*;
import java.util.*;
public class WireTypedIdentity {
    public static void main(String[] args)throws Exception{
        StaticJavaParser.getParserConfiguration().setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21);
        for(String folder:List.of("miroir-start/src/main/java","miroir-infrastructure/src/main/java","miroir-infrastructure/src/test/java","miroir-controller/src/main/java"))try(var files=Files.walk(Path.of(folder))){for(var path:files.filter(p->p.toString().endsWith(".java")).toList()){
            var unit=StaticJavaParser.parse(path);String before=unit.toString();boolean test=folder.contains("test");
            for(var create:unit.findAll(ObjectCreationExpr.class))if(create.getType().getNameAsString().equals("IdentitySupport")){
                Expression query;
                if(test)query=StaticJavaParser.parseExpression("new com.miroir.infrastructure.mongo.identity.MongoIdentityQueries(com.miroir.infrastructure.mongo.TestTransactions.template())");
                else{var method=create.findAncestor(MethodDeclaration.class).orElseThrow();method.addParameter("com.miroir.application.identity.IdentityQueries","identityQueries");query=new NameExpr("identityQueries");}
                create.setArgument(0,query);create.getArguments().remove(3);
            }
            if(folder.contains("miroir-controller"))for(var method:unit.findAll(MethodDeclaration.class)){
                var names=new HashSet<String>();
                for(var variable:method.findAll(VariableDeclarator.class))if(variable.getInitializer().orElse(null) instanceof MethodCallExpr call&&call.getNameAsString().equals("account")&&call.getScope().map(Object::toString).orElse("").equals("principal"))names.add(variable.getNameAsString());
                for(var call:new ArrayList<>(method.findAll(MethodCallExpr.class))){
                    if(call.getNameAsString().equals("text")&&call.getArguments().size()==2&&call.getArgument(0) instanceof NameExpr name&&names.contains(name.getNameAsString())&&call.getArgument(1).toString().equals("\"id\""))call.replace(new MethodCallExpr(name.clone(),"id"));
                    if(call.getNameAsString().equals("get")&&call.getScope().orElse(null) instanceof NameExpr name&&names.contains(name.getNameAsString())&&call.getArguments().size()==1&&call.getArgument(0).toString().equals("\"id\""))call.replace(new MethodCallExpr(name.clone(),"id"));
                    if(call.getNameAsString().equals("at")&&call.getArguments().size()==2&&call.getArgument(0) instanceof NameExpr name&&names.contains(name.getNameAsString())&&call.getArgument(1).isStringLiteralExpr()){
                        String field=call.getArgument(1).asStringLiteralExpr().asString();
                        if(Set.of("subscription.cycleId","subscription.planCode").contains(field))call.replace(new MethodCallExpr(new MethodCallExpr(name.clone(),"subscription"),field.substring(field.indexOf('.')+1)));
                    }
                    if(Set.of("profile","publicAccount").contains(call.getNameAsString())&&!call.getArguments().isEmpty()){
                        var argument=call.getArgument(0);
                        if(argument instanceof NameExpr name&&names.contains(name.getNameAsString()))call.setArgument(0,new MethodCallExpr(name.clone(),"id"));
                        if(argument instanceof MethodCallExpr account&&account.getNameAsString().equals("account")&&account.getScope().map(Object::toString).orElse("").equals("principal"))call.setArgument(0,StaticJavaParser.parseExpression("principal.id()"));
                    }
                }
            }
            if(!before.equals(unit.toString()))Files.writeString(path,unit.toString());
        }}
    }
}
