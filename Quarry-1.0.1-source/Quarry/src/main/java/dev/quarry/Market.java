package dev.quarry;

import com.google.gson.*;
import net.minecraft.client.MinecraftClient;
import java.math.*;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

final class Market {
    record Offer(String id,String seller,int count,BigDecimal price){
        BigDecimal unit(){return price.divide(BigDecimal.valueOf(count),8,RoundingMode.HALF_UP);}
    }
    record Receipt(String at,Offer offer){}
    static final Comparator<Offer> CHEAPEST=Comparator.comparing(Offer::unit).thenComparing(Offer::price);
    // Prefer the least expensive whole listing that covers this shortage.
    // When every available lot is smaller, recommend the lowest unit price.
    static int recommend(List<Offer> rows,int missing,BigDecimal budget){
        if(missing<1)return -1;
        int full=-1,partial=-1;
        for(int i=0;i<rows.size();i++){
            Offer offer=rows.get(i);
            if(offer.price.compareTo(budget)>0)continue;
            if(offer.count>=missing){
                if(full<0||offer.price.compareTo(rows.get(full).price)<0)full=i;
            }else if(partial<0||CHEAPEST.compare(offer,rows.get(partial))<0)partial=i;
        }
        return full>=0?full:partial;
    }
    private final Path ledger;
    final List<Receipt> history=new ArrayList<>();
    final Map<String,List<Offer>> results=new HashMap<>();
    private final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    private volatile long next;
    private volatile int generation;
    String status="Read only  /  manual purchases";
    boolean busy,ledgerError;
    Market(){this(Settings.FILE.resolveSibling("quarry-purchases.json"));}
    Market(Path ledger){
        this.ledger=ledger;
        if(Files.exists(ledger)){
            try{
                history.addAll(Arrays.asList(new Gson().fromJson(Files.readString(ledger),Receipt[].class)));
                spent();
            }catch(Exception e){history.clear();ledgerError=true;status="Check quarry-purchases.json";}
        }
    }
    BigDecimal spent(){
        return history.stream().map(r->r.offer.price).reduce(BigDecimal.ZERO,BigDecimal::add);
    }
    BigDecimal left(long limit){return BigDecimal.valueOf(limit).subtract(spent());}
    void record(Offer offer,long limit){
        if(ledgerError){status="Repair ledger file first";return;}
        if(offer.price.compareTo(left(limit))>0){status="Exceeds remaining budget";return;}
        Receipt receipt=new Receipt(Instant.now().toString(),offer);
        history.addFirst(receipt);
        try{
            Path tmp=ledger.resolveSibling("quarry-purchases.tmp");
            Files.writeString(tmp,new Gson().toJson(history));
            Files.move(tmp,ledger,StandardCopyOption.REPLACE_EXISTING);
            results.remove(offer.id);
            status="Logged manual purchase. Refresh for new listings";
        }catch(Exception e){history.removeFirst();status="Could not save receipt";}
    }
    static List<Offer> parse(String json,String id){
        var root=JsonParser.parseString(json).getAsJsonObject();
        var out=new ArrayList<Offer>();
        for(JsonElement e:root.getAsJsonArray("result")){
            var row=e.getAsJsonObject();
            var item=row.getAsJsonObject("item");
            String actual=item.get("id").getAsString().toLowerCase(Locale.ROOT);
            if(!actual.contains(":")) actual="minecraft:"+actual;
            if(!actual.equals(id)) continue;
            int n=item.get("count").getAsInt();
            BigDecimal price=row.get("price").getAsBigDecimal();
            if(n<=0||price.signum()<0||price.precision()>20||Math.abs((long)price.scale())>12) continue;
            if(row.has("time_left")&&row.get("time_left").getAsLong()<=0) continue;
            out.add(new Offer(id,row.getAsJsonObject("seller").get("name").getAsString(),n,price));
        }
        out.sort(CHEAPEST);
        return out;
    }
    static String key(){
        String env=System.getenv("DONUTSMP_API_KEY");
        if(env!=null&&!env.isBlank()) return env.trim();
        try{return Files.readString(Settings.FILE.resolveSibling("quarry-api-key.txt")).trim();}
        catch(Exception e){return "";}
    }
    void cancel(){generation++;busy=false;status="Search stopped";}
    void search(List<String> ids,int pages){
        if(busy){cancel();return;}
        if(ids.isEmpty()){status="No missing items";return;}
        String token=key();
        if(token.isBlank()){status="Set config/quarry-api-key.txt";return;}
        if(System.currentTimeMillis()<next){status="Wait "+((next-System.currentTimeMillis())/1000+1)+"s";return;}
        int ticket=++generation;
        busy=true;
        status="Searching "+ids.size()+" materials";
        ids.forEach(results::remove);
        CompletableFuture.runAsync(()->{
            Consumer<Runnable> publish=r->MinecraftClient.getInstance().execute(()->{if(generation==ticket) r.run();});
            try{
                for(String id:ids){
                    List<Offer> found=new ArrayList<>();
                    for(int page=1;page<=pages;page++){
                        Thread.sleep(Math.max(0,next-System.currentTimeMillis()));
                        if(generation!=ticket) return;
                        int index=page;
                        publish.accept(()->status="Page "+index+" / "+pages+"   "+shortName(id));
                        JsonObject body=new JsonObject();
                        body.addProperty("search",shortName(id).replace('_',' '));
                        body.addProperty("sort","lowest_price");
                        var request=HttpRequest.newBuilder(URI.create("https://api.donutsmp.net/v1/auction/list/"+page))
                            .timeout(Duration.ofSeconds(12)).header("Authorization","Bearer "+token)
                            .header("Content-Type","application/json")
                            .method("GET",HttpRequest.BodyPublishers.ofString(body.toString())).build();
                        next=System.currentTimeMillis()+650;
                        var response=http.send(request,HttpResponse.BodyHandlers.ofString());
                        int code=response.statusCode();
                        if(code==429){
                            long seconds=60;
                            try{seconds=Math.max(60,response.headers().firstValueAsLong("Retry-After").orElse(60));}
                            catch(NumberFormatException ignored){}
                            next=System.currentTimeMillis()+Math.min(seconds,86400)*1000;
                        }
                        if(code!=200){
                            publish.accept(()->status=switch(code){
                                case 401,403->"API key rejected";
                                case 429->"Rate limited. Search paused";
                                default->"API returned HTTP "+code;
                            });return;
                        }
                        var rows=parse(response.body(),id);
                        found.addAll(rows);
                        found.sort(CHEAPEST);
                        var copy=List.copyOf(found);
                        publish.accept(()->results.put(id,copy));
                        if(JsonParser.parseString(response.body()).getAsJsonObject().getAsJsonArray("result").isEmpty()) break;
                    }
                }
                publish.accept(()->status="Finished   /   sorted by unit price");
            }catch(Exception e){publish.accept(()->status="Network or response error");}
            finally{publish.accept(()->busy=false);}
        });
    }
    static String shortName(String id){return id.replace("minecraft:","");}
}
