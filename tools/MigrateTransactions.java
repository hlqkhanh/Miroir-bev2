import com.github.javaparser.*;
import com.github.javaparser.ast.*;
import com.github.javaparser.ast.body.*;
import com.github.javaparser.ast.expr.*;
import com.github.javaparser.ast.stmt.*;
import com.github.javaparser.ast.type.*;
import java.nio.file.*;
import java.util.*;

/** One-shot source migration. Source snapshots are retained under work/spring-data-oop-baseline. */
public class MigrateTransactions {
    static final Path ROOT = Path.of(".").toAbsolutePath().normalize();
    static final Map<Path, CompilationUnit> units = new LinkedHashMap<>();
    static final Map<Path, String> parsedBefore = new HashMap<>();
    static final Map<String, ClassOrInterfaceDeclaration> classes = new LinkedHashMap<>();
    static final Map<String, List<Integer>> removed = new HashMap<>();
    static final Map<String, List<String>> injected = new LinkedHashMap<>();
    static final Set<String> targets = new LinkedHashSet<>();
    static String simple(String name) { return name.substring(name.lastIndexOf('.') + 1); }
    static String fq(ClassOrInterfaceDeclaration c) {
        return c.findCompilationUnit().orElseThrow().getPackageDeclaration().orElseThrow().getNameAsString() + "." + c.getNameAsString();
    }
    static ClassOrInterfaceDeclaration declared(String type) { return classes.get(simple(type)); }
    static boolean uow(Parameter p) { return simple(p.getTypeAsString()).equals("UnitOfWork"); }
    static String variable(String fq) { String s = simple(fq); return "transactional" + s; }
    static void inject(ClassOrInterfaceDeclaration owner, String type) {
        List<String> types = injected.computeIfAbsent(owner.getNameAsString(), k -> new ArrayList<>());
        if (types.contains(type)) return;
        types.add(type);
        String variable = variable(type);
        owner.addField(type, variable, Modifier.Keyword.PRIVATE, Modifier.Keyword.FINAL);
        if (owner.getConstructors().isEmpty()) owner.addConstructor(Modifier.Keyword.PUBLIC);
        for (var ctor : owner.getConstructors()) {
            ctor.addParameter(type, variable);
            ctor.getBody().addStatement("this." + variable + " = " + variable + ";");
        }
    }
    static String resolve(String name, CompilationUnit unit) {
        if (name.contains(".")) return name;
        for (var imp : unit.getImports()) if (!imp.isAsterisk() && !imp.isStatic() && simple(imp.getNameAsString()).equals(name)) return imp.getNameAsString();
        if (classes.containsKey(name)) return fq(classes.get(name));
        return switch(name) {
            case "Predicate" -> "java.util.function.Predicate";
            case "List", "Map", "Set", "Date", "Collection", "Optional" -> "java.util." + name;
            case "Instant", "Clock" -> "java.time." + name;
            default -> name;
        };
    }
    static Type qualified(Type type, CompilationUnit unit) {
        var clone = type.clone();
        for (var t : new ArrayList<>(clone.findAll(ClassOrInterfaceType.class))) {
            if (t.getScope().isPresent()) continue;
            String full = resolve(t.getNameAsString(), unit);
            if (full.contains(".")) {
                var replacement = StaticJavaParser.parseClassOrInterfaceType(full);
                t.getTypeArguments().ifPresent(args -> replacement.setTypeArguments(new NodeList<>(args.stream().map(Type::clone).toList())));
                t.replace(replacement);
                if (t == clone) clone = replacement;
            }
        }
        return clone;
    }
    public static void main(String[] args) throws Exception {
        StaticJavaParser.getParserConfiguration().setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21);
        for (String module : List.of("domain", "application", "infrastructure", "controller", "start")) {
            try (var files = Files.walk(ROOT.resolve("miroir-" + module + "/src"))) {
                for (var path : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                    var unit = StaticJavaParser.parse(path);
                    units.put(path, unit);
                    parsedBefore.put(path, unit.toString());
                    if (path.toString().contains("src\\main\\java") || path.toString().contains("src/main/java"))
                        unit.getPrimaryType().filter(t -> t instanceof ClassOrInterfaceDeclaration).ifPresent(t -> classes.put(t.getNameAsString(), (ClassOrInterfaceDeclaration)t));
                }
            }
        }
        // Workflow coordinators have intentionally smaller boundaries and are migrated separately.
        for (var entry : classes.entrySet()) {
            var c = entry.getValue();
            if (!fq(c).contains(".application.") || !fq(c).contains(".usecase.") || Set.of("RunBillingWorkerUseCase", "DeleteShopOwnerAccountUseCase").contains(entry.getKey())) continue;
            if (c.findAll(MethodCallExpr.class).stream().noneMatch(MigrateTransactions::transaction)) continue;
            targets.add(entry.getKey());
            var indices = new ArrayList<Integer>();
            var ctor = c.getConstructors().getFirst();
            for (int i = 0; i < ctor.getParameters().size(); i++) if (uow(ctor.getParameter(i))) indices.add(i);
            removed.put(entry.getKey(), indices);
            for (var constructor : c.getConstructors()) constructor.getParameters().removeIf(MigrateTransactions::uow);
            c.getFields().stream().filter(f -> simple(f.getElementType().asString()).equals("UnitOfWork")).toList().forEach(Node::remove);
            c.findAll(ExpressionStmt.class).stream().filter(s -> s.toString().matches("this\\.work = work;\\s*")).toList().forEach(Node::remove);
            c.setFinal(false);
            // Transaction annotation belongs to public entry points, including private helper callers.
            for (var method : c.getMethods()) if (method.isPublic() && !method.isStatic())
                method.addAnnotation(StaticJavaParser.parseAnnotation("@org.springframework.transaction.annotation.Transactional(transactionManager = \"mongoTransactionManager\")"));
            for (var call : new ArrayList<>(c.findAll(MethodCallExpr.class))) if (transaction(call)) unwrap(call);
            c.findCompilationUnit().orElseThrow().getImports().removeIf(i -> i.getNameAsString().endsWith(".UnitOfWork"));
        }
        // Constructor signatures change consistently in production and tests.
        for (var unit : units.values()) for (var creation : unit.findAll(ObjectCreationExpr.class)) {
            var positions = removed.get(creation.getType().getNameAsString());
            if (positions == null) continue;
            for (int i = positions.size() - 1; i >= 0; i--) creation.getArguments().remove((int)positions.get(i));
        }
        // Use cases must be injected Spring beans; a `new` inside a facade bypasses the proxy.
        for (var entry : classes.entrySet()) {
            var owner = entry.getValue();
            if (!fq(owner).startsWith("com.miroir.application.")) continue;
            for (var creation : new ArrayList<>(owner.findAll(ObjectCreationExpr.class))) {
                String target = creation.getType().getNameAsString();
                if (!targets.contains(target)) continue;
                String type = fq(classes.get(target));
                inject(owner, type);
                creation.replace(new NameExpr(variable(type)));
            }
        }
        // Update explicit composition-root bean factories for the new constructor dependencies.
        for (var unit : units.values()) {
            if (!unit.getPackageDeclaration().map(p -> p.getNameAsString().equals("com.miroir.config")).orElse(false)) continue;
            for (var creation : unit.findAll(ObjectCreationExpr.class)) {
                var extra = injected.get(creation.getType().getNameAsString());
                if (extra == null) continue;
                var method = creation.findAncestor(MethodDeclaration.class).orElseThrow();
                for (var type : extra) {
                    String variable = variable(type);
                    if (method.getParameters().stream().noneMatch(p -> p.getNameAsString().equals(variable))) method.addParameter(type, variable);
                    creation.addArgument(variable);
                }
            }
        }
        var config = StaticJavaParser.parse("package com.miroir.config; @org.springframework.context.annotation.Configuration public class TransactionalUseCasesConfig {}");
        var configClass = config.getClassByName("TransactionalUseCasesConfig").orElseThrow();
        Set<String> existing = new HashSet<>();
        for (var unit : units.values()) if (unit.getPackageDeclaration().map(p -> p.getNameAsString().equals("com.miroir.config")).orElse(false))
            for (var method : unit.findAll(MethodDeclaration.class)) if (method.getAnnotationByName("Bean").isPresent()) existing.add(simple(method.getTypeAsString()));
        targets.add("CheckShopTryOnUseCase");
        for (String target : targets) {
            if (existing.contains(target)) continue;
            var c = classes.get(target);
            var ctor = c.getConstructors().getFirst();
            var method = configClass.addMethod(Character.toLowerCase(target.charAt(0)) + target.substring(1), Modifier.Keyword.PUBLIC);
            method.addAnnotation("org.springframework.context.annotation.Bean");
            method.setType(fq(c));
            var create = new ObjectCreationExpr().setType(fq(c));
            for (var parameter : ctor.getParameters()) {
                if (target.equals("AddCartItemUseCase") && parameter.getNameAsString().equals("eligible")) {
                    method.addParameter("com.miroir.application.catalog.CatalogSupport", "catalog");
                    create.addArgument(StaticJavaParser.parseExpression("shopId -> catalog.eligibleShops().stream().anyMatch(shop -> java.util.Objects.equals(shopId, shop.get(\"id\")))"));
                } else {
                    method.addParameter(qualified(parameter.getType(), c.findCompilationUnit().orElseThrow()), parameter.getNameAsString());
                    create.addArgument(parameter.getNameAsString());
                }
            }
            method.setBody(new BlockStmt().addStatement(new ReturnStmt(create)));
        }
        for (var entry : units.entrySet()) if (!entry.getValue().toString().equals(parsedBefore.get(entry.getKey()))) Files.writeString(entry.getKey(), entry.getValue().toString());
        Files.writeString(ROOT.resolve("miroir-start/src/main/java/com/miroir/config/TransactionalUseCasesConfig.java"), config.toString());
        Files.writeString(ROOT.resolve("work/transaction-migration-report.txt"), "Migrated transaction services: " + targets + "\nInjected dependencies: " + injected + "\n");
        System.out.println("Migrated " + targets.size() + " transaction service classes.");
    }
    static boolean transaction(MethodCallExpr call) {
        return call.getNameAsString().equals("transaction") && call.getScope().map(Object::toString).orElse("").equals("work");
    }
    static void unwrap(MethodCallExpr call) {
        var lambda = call.getArgument(0).asLambdaExpr();
        var body = lambda.getBody();
        if (body instanceof ExpressionStmt expression) {
            call.replace(expression.getExpression().clone());
            return;
        }
        var block = body.asBlockStmt().clone();
        var parent = call.getParentNode().orElseThrow();
        if (parent instanceof ReturnStmt) parent.replace(block);
        else if (parent instanceof ExpressionStmt) {
            // A Supplier's `return null` becomes ordinary completion of a void command.
            for (var ret : new ArrayList<>(block.findAll(ReturnStmt.class))) {
                if (ret.findAncestor(LambdaExpr.class).isPresent()) continue;
                if (ret.getExpression().map(Expression::isNullLiteralExpr).orElse(false)) ret.removeExpression();
            }
            parent.replace(block);
        } else throw new IllegalStateException("Unexpected transaction expression: " + parent);
    }
}
