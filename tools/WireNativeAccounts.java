import com.github.javaparser.*;
import com.github.javaparser.ast.*;
import com.github.javaparser.ast.body.*;
import com.github.javaparser.ast.expr.*;
import com.github.javaparser.ast.stmt.*;
import java.nio.file.*;
import java.util.*;
public class WireNativeAccounts {
    public static void main(String[] args)throws Exception{
        StaticJavaParser.getParserConfiguration().setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21);
        for(String folder:List.of("miroir-start/src/main/java","miroir-infrastructure/src/test/java"))try(var files=Files.walk(Path.of(folder))){for(var path:files.filter(p->p.toString().endsWith(".java")).toList()){
            var u=StaticJavaParser.parse(path);String before=u.toString();boolean test=folder.contains("test");
            for(var creation:u.findAll(ObjectCreationExpr.class)){
                String name=creation.getType().getNameAsString();if(!Set.of("MongoAccountRepository").contains(name))continue;
                Expression template;
                if(path.getFileName().toString().equals("MiroirApplication.java"))template=StaticJavaParser.parseExpression("store.template()");
                else if(test)template=StaticJavaParser.parseExpression("com.miroir.infrastructure.mongo.TestTransactions.template()");
                else {var m=creation.findAncestor(MethodDeclaration.class).orElseThrow();if(m.getParameters().stream().noneMatch(p->p.getNameAsString().equals("mongoTemplate")))m.addParameter("org.springframework.data.mongodb.core.MongoTemplate","mongoTemplate");template=new NameExpr("mongoTemplate");}
                creation.setArgument(0,template);
            }
            if(!u.toString().equals(before))Files.writeString(path,u.toString());
        }}
    }
}
