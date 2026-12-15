import com.github.javaparser.*;
import com.github.javaparser.ast.*;
import com.github.javaparser.ast.body.*;
import com.github.javaparser.ast.expr.*;
import com.github.javaparser.ast.stmt.*;
import java.nio.file.*;
import java.util.*;

public class CleanTransactionConstructors {
    public static void main(String[] args) throws Exception {
        StaticJavaParser.getParserConfiguration().setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21);
        var units = new LinkedHashMap<Path, CompilationUnit>();
        var before = new HashMap<Path, String>();
        for (String module : List.of("application", "infrastructure", "controller", "start")) {
            try (var files = Files.walk(Path.of("miroir-" + module + "/src"))) {
                for (var p : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                    var u = StaticJavaParser.parse(p); units.put(p, u); before.put(p, u.toString());
                }
            }
        }
        var removed = new HashMap<String, List<Integer>>();
        for (var entry : units.entrySet()) {
            if (!entry.getKey().toString().contains("miroir-application") || !entry.getKey().toString().contains("main")) continue;
            for (var c : entry.getValue().findAll(ClassOrInterfaceDeclaration.class)) {
                // Keep one field for each dependency instead of duplicating facade aliases.
                for (var field : new ArrayList<>(c.getFields())) {
                    if (field.getVariables().size() != 1) continue;
                    String name = field.getVariable(0).getNameAsString();
                    if (!name.startsWith("transactional")) continue;
                    var assignments = c.findAll(AssignExpr.class).stream().filter(a -> a.getValue().toString().equals(name) && !a.getTarget().toString().equals("this." + name)).toList();
                    if (assignments.size() != 1 || !assignments.getFirst().findAncestor(ConstructorDeclaration.class).isPresent()) continue;
                    field.remove();
                    c.findAll(ExpressionStmt.class).stream().filter(s -> s.toString().equals("this." + name + " = " + name + ";")).toList().forEach(Node::remove);
                }
                if (c.getConstructors().size() != 1) continue;
                var ctor = c.getConstructors().getFirst();
                var indices = new ArrayList<Integer>();
                for (int i = 0; i < ctor.getParameters().size(); i++) {
                    String name = ctor.getParameter(i).getNameAsString();
                    if (ctor.getBody().findAll(NameExpr.class).stream().noneMatch(n -> n.getNameAsString().equals(name))) indices.add(i);
                }
                if (indices.isEmpty()) continue;
                removed.put(c.getNameAsString(), indices);
                for (int i = indices.size() - 1; i >= 0; i--) ctor.getParameters().remove((int) indices.get(i));
            }
        }
        for (var unit : units.values()) for (var create : unit.findAll(ObjectCreationExpr.class)) {
            var indices = removed.get(create.getType().getNameAsString());
            if (indices != null) for (int i = indices.size() - 1; i >= 0; i--) create.getArguments().remove((int)indices.get(i));
        }
        for (var entry : units.entrySet()) if (!entry.getValue().toString().equals(before.get(entry.getKey()))) Files.writeString(entry.getKey(), entry.getValue().toString());
        System.out.println(removed);
    }
}
