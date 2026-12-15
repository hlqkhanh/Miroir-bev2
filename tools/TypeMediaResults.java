import com.github.javaparser.*;
import com.github.javaparser.ast.*;
import com.github.javaparser.ast.body.*;
import com.github.javaparser.ast.expr.*;
import java.nio.file.*;
import java.util.*;
public class TypeMediaResults {
    static boolean upload(Expression expression){return expression instanceof MethodCallExpr call&&call.getNameAsString().equals("upload")&&Set.of("media","media()").contains(call.getScope().map(Object::toString).orElse(""));}
    static ObjectCreationExpr result(MethodCallExpr map){
        var values=new HashMap<String,Expression>();for(int i=0;i<map.getArguments().size();i+=2)values.put(map.getArgument(i).asStringLiteralExpr().asString(),map.getArgument(i+1).clone());
        var create=new ObjectCreationExpr().setType("com.miroir.application.media.UploadedMedia");
        for(String field:List.of("secure_url","public_id","width","height","bytes"))create.addArgument(values.getOrDefault(field,new NullLiteralExpr()));
        create.addArgument(new BooleanLiteralExpr(values.containsKey("bytes")));return create;
    }
    public static void main(String[] args)throws Exception{
        StaticJavaParser.getParserConfiguration().setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21);
        for(String folder:List.of("miroir-application/src/main/java","miroir-controller/src/main/java","miroir-infrastructure/src/test/java"))try(var files=Files.walk(Path.of(folder))){for(var path:files.filter(p->p.toString().endsWith(".java")).toList()){
            var u=StaticJavaParser.parse(path);String before=u.toString();
            for(var method:u.findAll(MethodDeclaration.class)){
                var names=new HashSet<String>();
                for(var variable:method.findAll(VariableDeclarator.class))if(variable.getInitializer().map(TypeMediaResults::upload).orElse(false))names.add(variable.getNameAsString());
                for(var assign:method.findAll(AssignExpr.class))if(assign.getTarget() instanceof NameExpr name&&upload(assign.getValue()))names.add(name.getNameAsString());
                for(var variable:method.findAll(VariableDeclarator.class))if(names.contains(variable.getNameAsString())&&variable.getTypeAsString().replace(" ","").equals("Map<String,Object>"))variable.setType("com.miroir.application.media.UploadedMedia");
                for(var call:new ArrayList<>(method.findAll(MethodCallExpr.class))){
                    boolean media=call.getScope().map(scope->upload(scope)||scope instanceof NameExpr name&&names.contains(name.getNameAsString())).orElse(false);
                    if(media&&call.getNameAsString().equals("get")&&call.getArguments().size()==1&&call.getArgument(0).isStringLiteralExpr()){
                        String field=call.getArgument(0).asStringLiteralExpr().asString();String getter=switch(field){case "secure_url"->"url";case "public_id"->"publicId";case "width","height","bytes"->field;default->null;};
                        if(getter!=null)call.replace(new MethodCallExpr(call.getScope().orElseThrow().clone(),getter));
                    }
                    if(media&&call.getNameAsString().equals("getOrDefault")&&call.getArgument(0).toString().equals("\"bytes\""))call.replace(new MethodCallExpr(call.getScope().orElseThrow().clone(),"bytesOrDefault").addArgument(call.getArgument(1).clone()));
                    if(call.getNameAsString().equals("text")&&call.getArguments().size()==2&&(upload(call.getArgument(0))||call.getArgument(0) instanceof NameExpr name&&names.contains(name.getNameAsString()))){
                        String field=call.getArgument(1).toString();String getter=field.equals("\"secure_url\"")?"url":field.equals("\"public_id\"")?"publicId":null;
                        if(getter!=null)call.replace(new MethodCallExpr("str").addArgument(new MethodCallExpr(call.getArgument(0).clone(),getter)));
                    }
                }
                if(method.getNameAsString().equals("upload")&&method.getTypeAsString().replace(" ","").equals("Map<String,Object>")){
                    method.setType("com.miroir.application.media.UploadedMedia");
                    for(var ret:method.findAll(com.github.javaparser.ast.stmt.ReturnStmt.class))if(ret.getExpression().orElse(null) instanceof MethodCallExpr map&&map.getNameAsString().equals("m"))ret.setExpression(result(map));
                }
            }
            if(!before.equals(u.toString()))Files.writeString(path,u.toString());
        }}
    }
}
