import com.github.javaparser.*;
import com.github.javaparser.ast.*;
import com.github.javaparser.ast.body.*;
import com.github.javaparser.ast.expr.*;
import com.github.javaparser.ast.stmt.*;
import java.nio.file.*;
import java.util.*;
public class MigrateRemainingTransactions {
    static boolean tx(MethodCallExpr c){return c.getNameAsString().equals("transaction")&&c.getScope().map(Object::toString).orElse("").equals("work");}
    public static void main(String[] args)throws Exception{
        StaticJavaParser.getParserConfiguration().setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21);
        var units=new LinkedHashMap<Path,CompilationUnit>();var before=new HashMap<Path,String>();var removed=new HashMap<String,List<Integer>>();
        for(String module:List.of("application","infrastructure","controller","start"))try(var files=Files.walk(Path.of("miroir-"+module+"/src"))){for(var p:files.filter(p->p.toString().endsWith(".java")).toList()){var u=StaticJavaParser.parse(p);units.put(p,u);before.put(p,u.toString());}}
        for(var entry:units.entrySet()){
            if(!entry.getKey().toString().contains("miroir-application")||!entry.getKey().toString().contains("main"))continue;
            for(var c:entry.getValue().findAll(ClassOrInterfaceDeclaration.class)){
                var calls=c.findAll(MethodCallExpr.class).stream().filter(MigrateRemainingTransactions::tx).toList();
                boolean helperTransaction=c.getMethods().stream().anyMatch(m->!m.isPublic()&&m.findAll(MethodCallExpr.class).stream().anyMatch(MigrateRemainingTransactions::tx));
                for(var m:c.getMethods())if(m.isPublic()&&(helperTransaction||m.findAll(MethodCallExpr.class).stream().anyMatch(MigrateRemainingTransactions::tx))){
                    m.addAnnotation(StaticJavaParser.parseAnnotation("@org.springframework.transaction.annotation.Transactional(transactionManager=\"mongoTransactionManager\")"));c.setFinal(false);
                }
                for(var call:calls){var lambda=call.getArgument(0).asLambdaExpr();if(lambda.getBody() instanceof ExpressionStmt e){call.replace(e.getExpression().clone());continue;}var block=lambda.getBody().asBlockStmt().clone();var parent=call.getParentNode().orElseThrow();
                    if(parent instanceof ReturnStmt)parent.replace(block);
                    else if(parent instanceof ExpressionStmt&&parent.getParentNode().orElse(null) instanceof LambdaExpr)parent.replace(block);
                    else if(parent instanceof ExpressionStmt){for(var r:block.findAll(ReturnStmt.class))if(r.findAncestor(LambdaExpr.class).isEmpty()&&r.getExpression().map(Expression::isNullLiteralExpr).orElse(false))r.removeExpression();parent.replace(block);}
                    else throw new IllegalStateException("Unexpected transaction parent "+parent);
                }
                // UnitOfWork is now obsolete, including fields left unused by constructor injection.
                var names=c.getFields().stream().filter(f->f.getElementType().toString().endsWith("UnitOfWork")).flatMap(f->f.getVariables().stream()).map(v->v.getNameAsString()).toList();
                for(String name:names){
                    c.getFields().stream().filter(f->f.getVariables().stream().anyMatch(v->v.getNameAsString().equals(name))).toList().forEach(Node::remove);
                    c.findAll(ExpressionStmt.class).stream().filter(s->s.toString().equals("this."+name+" = "+name+";")).toList().forEach(Node::remove);
                }
                if(c.getConstructors().size()==1){var ctor=c.getConstructors().getFirst();var indices=new ArrayList<Integer>();for(int i=0;i<ctor.getParameters().size();i++)if(ctor.getParameter(i).getTypeAsString().endsWith("UnitOfWork"))indices.add(i);if(!indices.isEmpty()){removed.put(c.getNameAsString(),indices);for(int i=indices.size()-1;i>=0;i--)ctor.getParameters().remove((int)indices.get(i));}}
                entry.getValue().getImports().removeIf(i->i.getNameAsString().endsWith(".UnitOfWork"));
            }
        }
        for(var unit:units.values())for(var create:unit.findAll(ObjectCreationExpr.class)){var indices=removed.get(create.getType().getNameAsString());if(indices!=null)for(int i=indices.size()-1;i>=0;i--)create.getArguments().remove((int)indices.get(i));}
        // Obsolete factory parameters must not force Spring to resolve a removed abstraction.
        for(var entry:units.entrySet())if(entry.getValue().getPackageDeclaration().map(p->p.getNameAsString().equals("com.miroir.config")).orElse(false)){
            for(var method:entry.getValue().findAll(MethodDeclaration.class))method.getParameters().removeIf(p->p.getTypeAsString().endsWith("UnitOfWork")&&method.getBody().map(b->b.findAll(NameExpr.class).stream().noneMatch(n->n.getNameAsString().equals(p.getNameAsString()))).orElse(false));
        }
        for(var entry:units.entrySet())if(!entry.getValue().toString().equals(before.get(entry.getKey())))Files.writeString(entry.getKey(),entry.getValue().toString());
        System.out.println(removed);
    }
}
