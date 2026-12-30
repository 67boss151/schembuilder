package dev.quarry;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;
import net.minecraft.util.Util;
import net.minecraft.util.math.BlockPos;
import java.math.BigDecimal;
import java.nio.file.*;
import java.util.*;
import java.util.function.*;

final class Panel extends Screen {
    private static final int PAPER=0xff121923,CARD=0xff192331,LINE=0xff2b394a,INK=0xffe6f0fa,
        SUB=0xffa4b7ca,MINT=0xff69e4ca,AMBER=0xffffbf72,RED=0xffff8788;
    private static final String[] TABS={"Builder","Digger","Auction House","Settings"};
    private record Hit(int x,int y,int w,int h,Runnable action){
        boolean has(double a,double b){return a>=x&&a<x+w&&b>=y&&b<y+h;}
    }
    private final Quarry q;
    private final Settings s;
    private final Engine engine;
    private final Market market;
    private final List<Hit> zones=new ArrayList<>();
    private DrawContext g;
    private int x,y,w,h,top,bottom,mid,mx,my,scroll,max,other,otherMax;
    private boolean files,history,drag;
    private String selected;
    private Market.Offer confirm;
    private List<Path> paths=List.of();
    private TextFieldWidget editor;
    private Consumer<String> apply;
    private String caption;
    private Hit view;

    Panel(Quarry q){
        super(Text.literal("Quarry"));
        this.q=q;s=q.cfg;engine=q.engine;market=q.market;
    }
    @Override public boolean shouldPause(){return false;}
    @Override public void renderBackground(DrawContext ctx,int a,int b,float d){}
    private void rect(int a,int b,int width,int height,int color){g.fill(a,b,a+width,b+height,color);}
    private void label(String t,int a,int b,int color,int width){
        if(width<4) return;
        String str=textRenderer.getWidth(t)<=width?t:textRenderer.trimToWidth(t,width-6)+"…";
        g.drawText(textRenderer,str,a,b,color,false);
    }
    private void right(String str,int r,int b,int color){label(str,r-textRenderer.getWidth(str),b,color,w);}
    private void button(String text,int a,int b,int width,int color,Runnable action){
        Hit hit=new Hit(a,b,width,16,action);
        boolean over=hit.has(mx,my);
        if(action!=null) zones.add(hit);
        rect(a,b,width,16,over&&action!=null?0xff3a4b60:action==null?0xff18222e:LINE);
        String str=textRenderer.trimToWidth(text,Math.max(1,width-4));
        label(str,a+(width-textRenderer.getWidth(str))/2,b+4,action==null?0xff657586:color,width);
    }
    private void reset(){scroll=other=0;files=history=false;confirm=null;drag=false;}
    private String coords(BlockPos p){return p==null?"Unset":p.toShortString();}
    private String dims(BlockPos p){return p.getX()+" × "+p.getY()+" × "+p.getZ();}
    private void edit(String title,String initial,Consumer<String> done){
        editor=new TextFieldWidget(textRenderer,x+16,y+h/2-9,w-32,18,Text.literal(title));
        editor.setMaxLength(2048);editor.setText(initial);editor.setFocused(true);
        caption=title;apply=done;
    }
    private void accept(){
        try{apply.accept(editor.getText().trim());editor=null;q.save();}
        catch(IllegalArgumentException ex){caption="Invalid input. Check the value and try again";}
    }
    @Override public void render(DrawContext ctx,int mouseX,int mouseY,float delta){
        g=ctx;mx=mouseX;my=mouseY;
        zones.clear();view=null;
        w=Math.min(574,width-10);h=Math.min(350,height-10);
        x=(width-w)/2;y=(height-h)/2;mid=x+w/2;
        top=y+44;bottom=y+h-37;
        rect(0,0,width,height,0x99050910);
        rect(x-1,y-1,w+2,h+2,LINE);rect(x,y,w,h,PAPER);
        for(int i=0;i<3;i++) rect(x+8+i*4,y+11-2*i,3,5+2*i,MINT);
        label("QUARRY",x+25,y+7,INK,70);
        if(engine.operatorServer()!=null&&engine.job==null){
            button(engine.allowed()?"Use guide only":"Enable automation",x+w-141,y+3,115,MINT,engine::toggleOperatorServer);
        }else right(engine.allowed()?"AUTOMATION":"GUIDE ONLY",x+w-30,y+7,engine.allowed()?MINT:AMBER);
        button("×",x+w-20,y+3,16,SUB,this::close);
        for(int i=0;i<4;i++){
            int tab=i,l=x+5+i*(w-10)/4,r=x+5+(i+1)*(w-10)/4;
            button(TABS[i],l,y+23,r-l-2,i==q.tab?MINT:SUB,()->{q.tab=tab;reset();});
            if(tab==q.tab) rect(l,y+38,r-l-2,1,MINT);
        }
        if(files) library();
        else switch(q.tab){
            case 0->builder();
            case 1->digger();
            case 2->auction();
            case 3->settings();
        }
        if(q.tab<=1&&!files) controls();
        else{
            String info=files?"Choose a .litematic from schematics":q.tab==2?market.status:engine.status;
            label(info,x+8,bottom+6,q.tab==2?MINT:SUB,w-16);
            label(q.tab==2?"Listings only. Buy in-game, then log the purchase.":"K  Workshop    P  Pause / resume    End  Stop",x+8,bottom+21,SUB,w-16);
        }
        if(editor!=null){
            rect(0,0,width,height,0xc0060b12);zones.clear();
            int b=y+h/2;
            rect(x+8,b-35,w-16,76,CARD);
            label(caption,x+16,b-26,INK,w-32);
            editor.render(g,mx,my,delta);
            button("Cancel",x+w-128,b+16,53,SUB,()->editor=null);
            button("Apply",x+w-72,b+16,56,MINT,this::accept);
        }
    }
    private void controls(){
        Survey job=q.tab==0?q.build:q.dig;
        int b=bottom+16;
        label(engine.status,x+7,bottom+3,engine.paused?AMBER:SUB,w-14);
        boolean active=engine.job!=null;
        int step=(w-10)/3;
        button("Start",x+5,b,step-2,MINT,active||job==null||q.loading?null:()->{
            engine.start(job);if(engine.job!=null) close();
        });
        button(engine.paused?"Resume":"Pause",x+5+step,b,step-2,AMBER,!active?null:()->{
            engine.toggle();if(!engine.paused) close();
        });
        button("Stop",x+5+2*step,b,step-2,RED,!active?null:()->engine.stop("Stopped"));
    }
    private void openFiles(){
        try(var list=Files.walk(q.folder,6)){
            paths=list.filter(Files::isRegularFile).filter(p->p.toString().toLowerCase(Locale.ROOT).endsWith(".litematic"))
                .sorted().toList();files=true;scroll=0;
        }catch(Exception e){engine.status="Cannot open schematics folder";}
    }
    private void library(){
        button("Back",x+6,top,44,SUB,this::reset);
        button("Open folder",x+54,top,80,MINT,()->Util.getOperatingSystem().open(q.folder.toFile()));
        button("Refresh",x+138,top,60,INK,this::openFiles);
        int n=(bottom-top-20)/18;
        max=Math.max(0,paths.size()-n);scroll=Math.min(scroll,max);
        right(paths.size()+" files",x+w-9,top+4,SUB);
        if(paths.isEmpty()) label("Add a .litematic to the folder and refresh.",x+10,top+36,AMBER,w-20);
        for(int i=0;i<n&&i+scroll<paths.size();i++){
            Path p=paths.get(i+scroll);
            button(q.folder.relativize(p).toString(),x+6,top+21+i*18,w-12,INK,()->{reset();q.file(p);});
        }
    }
    private void grid(int a,int b,int ww,int hh){
        rect(a,b,ww,hh,0xff0c131d);
        for(int i=9;i<ww;i+=13) rect(a+i,b,1,hh,0xff162232);
        for(int j=9;j<hh;j+=13) rect(a,b+j,ww,1,0xff162232);
    }
    private void builder(){
        int l=x+6,r=mid+3,lw=mid-l-3,rw=x+w-6-r;
        button("Schematics",l,top,Math.min(96,lw-48),MINT,this::openFiles);
        button("Reset",l+lw-45,top,45,SUB,q.preview::reset);
        Survey job=q.build;
        int b=top+20,vh=bottom-b-39;
        grid(l,b,lw,vh);
        rect(r,top,rw,bottom-top,CARD);
        if(job==null){
            label("3D PREVIEW",l+7,b+8,SUB,lw-14);
            label("Select a schematic",l+7,b+vh/2,INK,lw-14);
            label("Materials",r+7,top+8,MINT,rw-14);
            label("Counts update as you build.",r+7,top+25,SUB,rw-14);
            label("Drag to orbit   /   scroll to zoom",l,b+vh+8,SUB,lw);
            return;
        }
        view=new Hit(l,b,lw,vh,null);
        q.preview.gui(g,job,l,b,lw,vh);
        label(job.plan.name,r+5,top+5,INK,rw-10);
        label(dims(job.plan.size)+"   "+job.plan.rotation+"°",r+5,top+18,SUB,rw-10);
        label(job.progress(),r+5,top+31,MINT,rw-10);
        rect(r+5,top+43,rw-10,2,LINE);
        if(job.passes>0) rect(r+5,top+43,(int)((rw-10)*(1-job.pending.cardinality()/(double)job.size)),2,MINT);
        label("Material",r+5,top+51,SUB,rw-70);right("All / Short",r+rw-5,top+51,SUB);
        int rows=(bottom-top-63)/17;
        max=Math.max(0,job.lines.size()-rows);scroll=Math.min(scroll,max);
        for(int i=0;i<rows&&i+scroll<job.lines.size();i++){
            var row=job.lines.get(i+scroll);int yy=top+63+i*17;
            g.drawItem(row.item().getDefaultStack(),r+3,yy);
            String count=row.total()+" / "+row.missing();
            label(row.item().getName().getString(),r+21,yy+4,INK,rw-31-textRenderer.getWidth(count));
            right(count,r+rw-5,yy+4,row.missing()>0?AMBER:MINT);
        }
        int yy=bottom-35;
        button("Here",l,yy,37,INK,()->q.move(q.target(true)));
        button("Turn",l+39,yy,36,INK,()->q.load(job.plan::turn,q.origin));
        label(coords(q.origin),l+78,yy+4,SUB,lw-78);
        adjust(l,yy+18,lw,(offset)->q.move(q.origin.add(offset)));
    }
    private void adjust(int a,int b,int ww,Consumer<BlockPos> change){
        for(int i=0;i<6;i++){
            int k=i;
            button("XYZ".charAt(i/2)+(i%2==0?"-":"+"),a+ww*i/6,b,ww/6-1,INK,()->{
                int n=(k%2==0?-1:1)*(hasShiftDown()?10:1);
                change.accept(new BlockPos(k/2==0?n:0,k/2==1?n:0,k/2==2?n:0));
            });
        }
    }
    private void digger(){
        int l=x+6,r=mid+3,lw=mid-l-3,rw=x+w-r-6;
        int bh=bottom-top;
        grid(l,top,lw,bh);
        for(int i=0;i<2;i++){
            boolean first=i==0;
            int yy=top+i*20;
            button(first?"Set A":"Set B",r,yy,43,MINT,()->q.corner(first));
            label(coords(first?q.a:q.b),r+48,yy+4,INK,rw-48);
        }
        button(Area.ORDERS[q.order],r,top+41,rw,INK,()->{
            if(q.editable()){q.order=(q.order+1)%Area.ORDERS.length;q.area();}
        });
        label("Adjust B   /   Shift ×10",r,top+63,SUB,rw);
        adjust(r,top+76,rw,offset->{if(q.editable()&&q.b!=null){q.b=q.b.add(offset);q.area();}});
        button("Edit skip list",r,top+96,rw,AMBER,this::skip);
        label("[  First     ]  Second",r,top+119,SUB,rw);
        if(q.dig==null){label("Mark two corners",l+8,top+9,INK,lw-16);return;}
        BlockPos size=q.dig.area.size();
        label(dims(size),l+7,top+7,AMBER,lw-14);
        label(q.dig.progress(),l+7,bottom-16,MINT,lw-14);
        float scale=Math.min((lw-24f)/(size.getX()+size.getZ()),(bh-55f)/(size.getY()+.46f*(size.getX()+size.getZ())));
        int ax=Math.max(2,(int)(size.getX()*scale)),az=Math.max(2,(int)(size.getZ()*scale)),ay=Math.max(2,(int)(size.getY()*scale));
        int left=l+(lw-ax-az)/2,base=top+(bh-ay-(int)((ax+az)*.46))/2;
        for(int i=0;i<=ax+az;i++){
            int high=base+(int)(Math.abs(i-az)*.46),low=base+(int)((ax+az-Math.abs(i-ax))*.46);
            rect(left+i,high,1,low-high+1,0xfff3bd79);
            rect(left+i,low,1,ay,i<ax?0xffc48248:0xff935638);
        }
    }
    private void skip(){
        if(q.editable()) edit("Skip blocks  /  comma-separated IDs",s.skip,v->{
            for(String key:v.split(",")) if(!key.isBlank()){
                var id=net.minecraft.util.Identifier.tryParse(key.trim());
                if(id==null||!net.minecraft.registry.Registries.BLOCK.containsId(id)) throw new IllegalArgumentException();
            }
            s.skip=v;if(q.dig!=null)q.area();
        });
    }

    private static String cash(BigDecimal n){return "$"+n.setScale(2,java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();}
    private void budget(){edit("Spending limit  /  whole in-game dollars",Long.toString(s.limit),value->{
        long n=Long.parseLong(value);
        if(n<0||n>1000000000000L) throw new IllegalArgumentException();
        s.limit=n;
    });}
    private void auction(){
        var needs=q.build==null?List.<Materials.Line>of():q.build.lines.stream().filter(row->row.missing()>0).toList();
        if(selected==null&&!needs.isEmpty()) selected=needs.getFirst().id();
        int l=x+6,r=mid-18,lw=r-l-5,rw=x+w-6-r;
        button(market.busy?"Cancel":"Find all",l,top,57,MINT,()->market.search(needs.stream().map(Materials.Line::id).toList(),s.pages));
        button(history?"Listings":"History",l+60,top,55,INK,()->{history=!history;other=0;confirm=null;});
        button("Limit  $"+s.limit,r,top,rw,AMBER,this::budget);
        label("Spent  "+cash(market.spent()),l,top+22,INK,lw);
        label("Available  "+cash(market.left(s.limit)),r,top+22,MINT,rw);
        label("Missing",l,top+37,SUB,lw);
        label(history?"Purchase history":selected==null?"Listings":Market.shortName(selected)+"   /   per unit",r,top+37,SUB,rw);
        int n=(bottom-top-49)/18;
        max=Math.max(0,needs.size()-n);scroll=Math.min(scroll,max);
        if(needs.isEmpty()) label("No shortages",l,top+55,SUB,lw);
        for(int i=0;i<n&&scroll+i<needs.size();i++){
            var item=needs.get(i+scroll);
            button(item.missing()+" "+item.item().getName().getString(),l,top+49+i*18,lw,item.id().equals(selected)?MINT:INK,()->{
                selected=item.id();history=false;other=0;confirm=null;
                if(!market.busy) market.search(List.of(selected),s.pages);
            });
        }
        if(confirm!=null){
            label("Log a completed purchase?",r,top+53,AMBER,rw);
            label(confirm.count()+" × "+Market.shortName(confirm.id()),r,top+66,INK,rw);
            label(confirm.seller()+"   "+cash(confirm.price()),r,top+79,INK,rw);
            button("Cancel",r,top+94,rw/2-2,SUB,()->confirm=null);
            button("Log paid",r+rw/2,top+94,rw/2,MINT,()->{market.record(confirm,s.limit);confirm=null;});
            return;
        }
        var rows=market.results.getOrDefault(selected,List.of());
        int count=history?market.history.size():rows.size();
        otherMax=Math.max(0,count-n);other=Math.min(other,otherMax);
        if(count==0) label(history?"No receipts":market.results.containsKey(selected)?"No matching stock":"Select a missing material",r,top+55,SUB,rw);
        int shortfall=needs.stream().filter(row->row.id().equals(selected)).mapToInt(Materials.Line::missing).sum();
        BigDecimal budget=market.left(s.limit);
        int best=history?-1:Market.recommend(rows,shortfall,budget);
        for(int j=0;j<count;j++){
            int idx=best>0?(j==0?best:j<=best?j-1:j):j;
            var offer=history?market.history.get(j).offer():rows.get(idx);
            boolean fits=offer.price().compareTo(budget)<=0;
            if(j>=other&&j<other+n){
                int yy=top+49+(j-other)*18;
                if(history) label(offer.count()+" "+Market.shortName(offer.id())+"  "+cash(offer.price())+"  "+market.history.get(j).at().substring(0,10),r,yy+4,INK,rw);
                else button(offer.count()+"×  "+cash(offer.unit())+"  "+offer.seller()+"  "+cash(offer.price()),r,yy,rw,!fits?RED:idx==best?MINT:INK,()->{
                    if(fits)confirm=offer;else market.status="Above available budget";
                });
            }
        }
    }
    private void option(int a,int b,int ww,String name,String value,Runnable minus,Runnable plus){
        label(name,a,b+4,SUB,ww-78);
        button("-",a+ww-77,b,15,SUB,minus);button("+",a+ww-15,b,15,MINT,plus);
        right(value,a+ww-19,b+4,INK);
    }
    private void check(int a,int b,int ww,String name,boolean value,Runnable toggle){
        button(name+"   "+(value?"ON":"OFF"),a,b,ww,value?MINT:SUB,toggle);
    }
    private void settings(){
        int l=x+7,r=mid+4,lw=mid-l-4,rw=x+w-r-7,b=top+15;
        label("Timing  /  ticks",l,top+1,MINT,lw);
        label("Interaction",r,top+1,MINT,rw);
        option(l,b,lw,"Build gap",s.placeDelay+"t",()->s.placeDelay=Math.max(1,s.placeDelay-1),()->s.placeDelay=Math.min(40,s.placeDelay+1));
        option(l,b+19,lw,"Mine gap",s.mineDelay+"t",()->s.mineDelay=Math.max(0,s.mineDelay-1),()->s.mineDelay=Math.min(40,s.mineDelay+1));
        option(l,b+38,lw,"Turn",s.turnSpeed+"°",()->s.turnSpeed=Math.max(2,s.turnSpeed-2),()->s.turnSpeed=Math.min(45,s.turnSpeed+2));
        option(l,b+57,lw,"Path range",s.walkRange+"m",()->s.walkRange=Math.max(4,s.walkRange-2),()->s.walkRange=Math.min(24,s.walkRange+2));
        option(l,b+76,lw,"Timeout",s.timeout+"t",()->s.timeout=Math.max(20,s.timeout-10),()->s.timeout=Math.min(200,s.timeout+10));
        option(l,b+95,lw,"AH pages",""+s.pages,()->s.pages=Math.max(1,s.pages-1),()->s.pages=Math.min(10,s.pages+1));
        check(r,b,rw,"Walk",s.walk,()->s.walk=!s.walk);
        check(r,b+19,rw,"Refill hotbar",s.restock,()->s.restock=!s.restock);
        check(r,b+38,rw,"Protect tools",s.protect,()->s.protect=!s.protect);
        check(r,b+57,rw,"World preview",s.ghost,()->s.ghost=!s.ghost);
        button("Spending limit",r,b+76,rw,INK,this::budget);
        button("Skip blocks",r,b+95,rw,INK,this::skip);
        button(engine.depot.link==null?"Link storage":"Unlink storage",r,b+114,rw,AMBER,()->{
            if(!q.editable())return;
            var p=q.target(false);
            if(engine.depot.link!=null){engine.depot.link=null;engine.status="Storage unlinked";}
            else if(engine.depot.valid(p)){
                engine.depot.link=p;engine.status="Restock and unload new stacks at "+coords(p);
            }else engine.status="Aim at a chest or barrel";
        });
        label(engine.depot.link==null?"Storage off":coords(engine.depot.link),l,b+118,SUB,lw);
    }
    @Override public boolean mouseClicked(double a,double b,int button){
        if(button!=0) return false;
        if(editor!=null&&editor.isMouseOver(a,b)) return editor.mouseClicked(a,b,button);
        for(Hit hit:zones) if(hit.has(a,b)){
            hit.action.run();if(q.tab==3) q.save();return true;
        }
        drag=editor==null&&view!=null&&view.has(a,b);
        return drag;
    }
    @Override public boolean mouseReleased(double a,double b,int button){drag=false;return true;}
    @Override public boolean mouseDragged(double a,double b,int button,double dx,double dy){
        if(drag){
            q.preview.yaw+=(float)dx;
            q.preview.pitch=Math.clamp(q.preview.pitch+(float)dy,-89f,89f);
        }
        return drag;
    }
    @Override public boolean mouseScrolled(double a,double b,double horizontal,double vertical){
        if(editor!=null) return true;
        int n=(int)Math.signum(vertical);
        if(view!=null&&view.has(a,b)) q.preview.zoom=Math.clamp(q.preview.zoom*(float)Math.pow(1.16,n),.25f,8f);
        else if(q.tab==2&&a>=mid-18) other=Math.clamp(other-n,0,otherMax);
        else scroll=Math.clamp(scroll-n,0,max);
        return true;
    }
    @Override public boolean keyPressed(int key,int scan,int mods){
        if(editor!=null){
            if(key==256)editor=null;else if(key==257||key==335) accept();else editor.keyPressed(key,scan,mods);
            return true;
        }
        if(key==256&&files){reset();return true;}
        if(q.panel.matchesKey(key,scan)){close();return true;}
        if(q.stop.matchesKey(key,scan)){engine.stop("Stopped");return true;}
        return super.keyPressed(key,scan,mods);
    }
    @Override public boolean charTyped(char ch,int mods){return editor!=null&&editor.charTyped(ch,mods);}
    @Override public void removed(){q.save();}
}
