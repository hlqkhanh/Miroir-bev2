import com.github.javaparser.*;
import com.github.javaparser.ast.*;
import com.github.javaparser.ast.body.*;
import com.github.javaparser.ast.expr.*;
import java.nio.file.*;
import java.util.*;
public class TypeCartWorkflow {
    public static void main(String[] args)throws Exception{
        StaticJavaParser.getParserConfiguration().setLanguageLevel(ParserConfiguration.LanguageLevel.JAVA_21);
        var path=Path.of("miroir-application/src/main/java/com/miroir/application/commerce/CartSupport.java");var u=StaticJavaParser.parse(path);var c=u.getClassByName("CartSupport").orElseThrow();
        c.getFields().stream().filter(f->Set.of("ReadStore","CatalogSupport").contains(f.getElementType().toString())).toList().forEach(Node::remove);
        c.addField("CartReadPort","reads",Modifier.Keyword.PRIVATE,Modifier.Keyword.FINAL);
        var ctor=c.getConstructors().getFirst();ctor.getParameters().remove(0);ctor.getParameters().remove(0);ctor.getParameters().add(0,new Parameter(StaticJavaParser.parseType("CartReadPort"),"reads"));
        ctor.getBody().getStatements().removeIf(s->s.toString().equals("this.store = store;")||s.toString().equals("this.catalog = catalog;"));ctor.getBody().addStatement("this.reads = reads;");
        c.getMethodsByName("enrich").getFirst().setBody(StaticJavaParser.parseBlock("{return reads.presentation(view(userId,override),cost);}"));
        c.getMembers().removeIf(m->m.isRecordDeclaration()&&m.asRecordDeclaration().getNameAsString().equals("CartEntry"));
        for(var m:c.getMethodsByName("selectAddress"))for(var call:new ArrayList<>(m.findAll(MethodCallExpr.class)))if(call.getNameAsString().equals("one")&&call.getScope().map(Object::toString).orElse("").equals("store"))call.getParentNode().orElseThrow().replace(StaticJavaParser.parseExpression("reads.ownsAddress(userId,str(addressId))"));
        c.addMember(StaticJavaParser.parseBodyDeclaration("""
            public CartView view(String userId, List<com.miroir.domain.commerce.model.CartLine> override) {
                var snapshot = reads.load(userId, override);
                var productIndex = new HashMap<String, CartReadPort.Product>();
                snapshot.products().forEach(product -> productIndex.put(product.id(), product));
                var shopIndex = new HashMap<String, CartReadPort.Shop>();
                snapshot.shops().forEach(shop -> shopIndex.put(shop.id(), shop));
                // This Map is an index by shop ID, not an untyped business document.
                var groups = new LinkedHashMap<String, List<CartView.Item>>();
                var groupShops = new HashMap<String, CartReadPort.Shop>();
                for (var line : snapshot.cart().items()) {
                    var product = productIndex.get(line.productId());
                    var variant = product == null ? null : product.variants().stream()
                            .filter(value -> Objects.equals(value.id(),line.variantId())).findFirst().orElse(null);
                    var shop = product == null ? null : shopIndex.get(product.shopId());
                    var assessment = CartPolicy.assess(
                            product == null ? null : new CartPolicy.Product(product.shopId(),product.status(),product.availability(),product.unitPrice()),
                            variant == null ? null : new CartPolicy.Variant(variant.active(),variant.stock()),
                            shop == null ? null : new CartPolicy.Shop(shop.id(),shop.status()),line.quantity(),snapshot.eligibleShopIds());
                    String groupId = product == null ? "unavailable" : product.shopId();
                    groups.computeIfAbsent(groupId, ignored -> new ArrayList<>()).add(new CartView.Item(line,product,variant,assessment));
                    if (shop != null) groupShops.put(groupId,shop);
                }
                var priced = groups.values().stream().flatMap(List::stream).map(item ->
                        new com.miroir.domain.commerce.model.CartPricing.Line(item.productId(),item.variantId(),
                                item.shopId() == null ? "" : item.shopId(),item.product() == null ? "" : item.product().name(),
                                new com.miroir.domain.shared.Money(item.product() == null ? 0 : item.product().unitPrice()),item.quantity(),item.available())).toList();
                var discount = com.miroir.domain.commerce.model.CartPricing.welcomeDiscount(priced,snapshot.welcomeAvailable()).orElse(null);
                var result = new ArrayList<CartView.Group>();
                long subtotal = 0, total = 0;
                for (var entry : groups.entrySet()) {
                    var shop = groupShops.get(entry.getKey());
                    long groupSubtotal = entry.getValue().stream().mapToLong(CartView.Item::lineTotal).sum();
                    long amount = discount != null && shop != null && Objects.equals(discount.shopId(),shop.id()) ? discount.amount().amount() : 0;
                    result.add(new CartView.Group(shop,List.copyOf(entry.getValue()),groupSubtotal,amount,groupSubtotal-amount));
                    subtotal += groupSubtotal;
                    total += groupSubtotal-amount;
                }
                return new CartView(snapshot.cart(),List.copyOf(result),snapshot.cart().items().stream().mapToLong(CartReadPort.Line::quantity).sum(),
                        subtotal,discount,discount == null ? 0 : discount.amount().amount(),total);
            }
            """));
        Files.writeString(path,u.toString());
        for(String folder:List.of("miroir-start/src/main/java","miroir-infrastructure/src/test/java"))try(var files=Files.walk(Path.of(folder))){for(var p:files.filter(f->f.toString().endsWith(".java")).toList()){
            var unit=StaticJavaParser.parse(p);String before=unit.toString();boolean test=folder.contains("test");
            for(var create:unit.findAll(ObjectCreationExpr.class))if(create.getType().getNameAsString().equals("CartSupport")){
                var catalog=create.getArgument(1).clone();create.getArguments().remove(0);create.getArguments().remove(0);
                Expression read;
                if(test)read=new ObjectCreationExpr().setType("com.miroir.infrastructure.mongo.commerce.MongoCartReadAdapter").addArgument(StaticJavaParser.parseExpression("com.miroir.infrastructure.mongo.TestTransactions.template()")).addArgument(catalog);
                else{var method=create.findAncestor(MethodDeclaration.class).orElseThrow();method.addParameter("com.miroir.application.commerce.CartReadPort","cartReads");read=new NameExpr("cartReads");}
                create.getArguments().add(0,read);
            }
            if(!before.equals(unit.toString()))Files.writeString(p,unit.toString());
        }}
    }
}
