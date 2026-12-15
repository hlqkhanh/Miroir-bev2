import com.github.javaparser.*;
import com.github.javaparser.ast.body.*;
import com.github.javaparser.ast.expr.*;
import com.github.javaparser.ast.stmt.*;
import java.nio.file.*;
public class ExtractPasswordResetTransactions {
    public static void main(String[] args) throws Exception {
        StaticJavaParser.getParserConfiguration().setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21);
        var path=Path.of("miroir-application/src/main/java/com/miroir/application/identity/PasswordResetCommands.java");
        var original=StaticJavaParser.parse(path); var command=original.getClassByName("PasswordResetCommands").orElseThrow();
        var unit=original.clone(); var tx=unit.getClassByName("PasswordResetCommands").orElseThrow(); tx.setName("PasswordResetTransactions").setFinal(false);
        tx.getConstructors().getFirst().setName("PasswordResetTransactions");
        tx.getFields().stream().filter(f->f.toString().contains("UnitOfWork")||f.toString().contains("ResetMailPort")).toList().forEach(f->f.remove());
        var ctor=tx.getConstructors().getFirst(); ctor.getParameters().removeIf(p->p.getNameAsString().equals("work")||p.getNameAsString().equals("mail"));
        ctor.getBody().getStatements().removeIf(s->s.toString().contains("this.mail")||s.toString().contains("this.work"));
        var issue=tx.addMethod("issue", com.github.javaparser.ast.Modifier.Keyword.PUBLIC).setType("Issued");
        issue.addParameter("String","email").addParameter("String","type");
        var request=command.getMethodsByName("request").getFirst();
        var calls=request.findAll(MethodCallExpr.class).stream().filter(c->c.getNameAsString().equals("transaction")).toList();
        issue.setBody(calls.getFirst().getArgument(0).asLambdaExpr().getBody().asBlockStmt().clone());
        var verify=tx.addMethod("verify", com.github.javaparser.ast.Modifier.Keyword.PUBLIC).setType("boolean");
        verify.addParameter("String","email").addParameter("String","type").addParameter("String","code").addParameter("String","password");
        var check=command.getMethodsByName("check").getFirst();
        verify.setBody(check.findAll(MethodCallExpr.class).stream().filter(c->c.getNameAsString().equals("transaction")).findFirst().orElseThrow().getArgument(0).asLambdaExpr().getBody().asBlockStmt().clone());
        tx.getMethods().stream().filter(m->!java.util.Set.of("hash","issue","verify").contains(m.getNameAsString())).toList().forEach(m->m.remove());
        for(var method:java.util.List.of(issue,verify)) method.addAnnotation(StaticJavaParser.parseAnnotation("@org.springframework.transaction.annotation.Transactional(transactionManager=\"mongoTransactionManager\")"));
        Files.writeString(path.resolveSibling("PasswordResetTransactions.java"),unit.toString());
        // Retain validation, outward errors and email delivery outside the database transaction.
        command.getFields().stream().filter(f->!f.toString().contains("ResetMailPort")&&!f.toString().contains("int ttl")).toList().forEach(f->f.remove());
        command.addField("PasswordResetTransactions","transactions",com.github.javaparser.ast.Modifier.Keyword.PRIVATE,com.github.javaparser.ast.Modifier.Keyword.FINAL);
        var cc=command.getConstructors().getFirst(); cc.getParameters().clear(); cc.addParameter("PasswordResetTransactions","transactions").addParameter("ResetMailPort","mail").addParameter("int","ttl");
        cc.setBody(StaticJavaParser.parseBlock("{this.transactions=transactions;this.mail=mail;this.ttl=ttl;}"));
        command.getMethodsByName("hash").getFirst().remove(); command.getMembers().removeIf(m->m.isRecordDeclaration());
        request.findAll(MethodCallExpr.class).stream().filter(c->c.getNameAsString().equals("transaction")).toList().forEach(c->c.replace(StaticJavaParser.parseExpression("transactions.issue(email,type)")));
        check.findAll(MethodCallExpr.class).stream().filter(c->c.getNameAsString().equals("transaction")).toList().forEach(c->c.replace(StaticJavaParser.parseExpression("transactions.verify(email,type,code,password)")));
        Files.writeString(path,original.toString());
        var supportPath=path.resolveSibling("PasswordResetSupport.java"); var support=StaticJavaParser.parse(supportPath); var sc=support.getClassByName("PasswordResetSupport").orElseThrow().getConstructors().getFirst();
        sc.getParameters().clear(); sc.addParameter("PasswordResetCommands","commands"); sc.setBody(StaticJavaParser.parseBlock("{this.commands=commands;}")); Files.writeString(supportPath,support.toString());
        var configPath=Path.of("miroir-start/src/main/java/com/miroir/config/RuntimeConfig.java"); var config=StaticJavaParser.parse(configPath); var factory=config.getClassByName("RuntimeConfig").orElseThrow().getMethodsByName("reset").getFirst();
        factory.getParameters().clear(); factory.addParameter("PasswordResetCommands","commands"); factory.setBody(StaticJavaParser.parseBlock("{return new PasswordResetSupport(commands);}")); Files.writeString(configPath,config.toString());
        var txConfigPath=Path.of("miroir-start/src/main/java/com/miroir/config/TransactionalUseCasesConfig.java"); var txConfig=StaticJavaParser.parse(txConfigPath); var tc=txConfig.getClassByName("TransactionalUseCasesConfig").orElseThrow();
        tc.addMember(StaticJavaParser.parseBodyDeclaration("@org.springframework.context.annotation.Bean public com.miroir.application.identity.PasswordResetTransactions passwordResetTransactions(com.miroir.domain.identity.repository.ResetChallengeRepository resets, com.miroir.application.shared.SecurityPort security, org.springframework.core.env.Environment env) {return new com.miroir.application.identity.PasswordResetTransactions(resets,security,Integer.parseInt(env.getProperty(\"PASSWORD_RESET_OTP_TTL_MINUTES\",\"10\")));}"));
        tc.addMember(StaticJavaParser.parseBodyDeclaration("@org.springframework.context.annotation.Bean public com.miroir.application.identity.PasswordResetCommands passwordResetCommands(com.miroir.application.identity.PasswordResetTransactions transactions, com.miroir.application.identity.ResetMailPort mail, org.springframework.core.env.Environment env) {return new com.miroir.application.identity.PasswordResetCommands(transactions,mail,Integer.parseInt(env.getProperty(\"PASSWORD_RESET_OTP_TTL_MINUTES\",\"10\")));}"));
        Files.writeString(txConfigPath,txConfig.toString());
    }
}
