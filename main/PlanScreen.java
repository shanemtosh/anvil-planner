package local.anvilplanner.client;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.MenuAccess;
import net.minecraft.client.input.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.HashedStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.*;

/** Read-only visualization of a synchronized vanilla menu. No local stack moves. */
public final class PlanScreen extends Screen implements MenuAccess<ChestMenu> {
    private static final int INK=0xff363636, WHITE=0xfffafafa, BLUE=0xffacdfff, GREEN=0xffb0fc82,
            RED=0xffffa6a0, MUTED=0xffc2c5cb, DARK=0xff34343d, HOVER=0xff555668, PANEL=0xffc6c6c6;
    private final ChestMenu menu;
    private int x,y,w,h,mid,gearScroll,detailScroll;
    private boolean steps;
    private Button combine,details,clear,prev,next;
    private final Button[] tabs=new Button[3];
    private static final int[] ROWS={18,19,20,21,23};
    private int rowHeight() {return (h-88)/ROWS.length;}
    private int pending=-1;
    public PlanScreen(ChestMenu menu) { super(Component.literal("Anvil Planner")); this.menu=menu; }
    @Override public ChestMenu getMenu() { return menu; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public boolean isInGameUi() { return true; }
    @Override public void onClose() {
        if (minecraft.player!=null && minecraft.player.containerMenu==menu) minecraft.player.closeContainer();
        super.onClose();
    }
    @Override public boolean keyPressed(KeyEvent e) {
        if (minecraft.options.keyInventory.matches(e)) { onClose(); return true; }
        return super.keyPressed(e);
    }
    static void send(AbstractContainerMenu m,int slot,int button) {
        var mc=Minecraft.getInstance();
        if (mc.player==null || mc.player.containerMenu!=m || mc.getConnection()==null) return;
        mc.getConnection().send(new ServerboundContainerClickPacket(m.containerId,m.getStateId(),(short)slot,
                (byte)button,ContainerInput.PICKUP,new Int2ObjectOpenHashMap<>(),HashedStack.EMPTY));
    }
    private void click(int slot) { click(slot,0); }
    private void click(int slot,int side) {
        if (pending==menu.getStateId()) return;
        pending=menu.getStateId(); send(menu,slot,side);
    }
    private Button button(String label,int left,int top,int width,int height,Runnable fn) {
        return addRenderableWidget(Button.builder(Component.literal(label),b->fn.run()).bounds(left,top,width,height).build());
    }
    @Override protected void init() {
        w=Math.min(404,width-8); h=Math.min(246,height-30)-21;
        x=(width-w)/2; y=(height-h+43)/2; mid=x+w/2-4;
        button("Repair & Rename",x,y-43,100,20,()->click(22));
        button("Planner",x+102,y-43,74,20,()->{}).active=false;
        String[] labels={"All Books","Inventory","Nearby Storage"};
        for(int i=0;i<tabs.length;i++) {
            final int slot=11+i*2;
            tabs[i]=button(labels[i],x+5+i*(w-8)/3,y-17,(w-8)/3-2,17,()->click(slot));
            tabs[i].setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Changing source clears selected books but keeps your gear.")));
        }
        prev=button("<",x+8,y+h-19,24,15,()->click(9));
        next=button(">",mid-30,y+h-19,24,15,()->click(17));
        clear=button("Clear",mid-50,y+5,44,15,()->click(26));
        combine=button("Combine All",mid+8,y+h-27,x+w-mid-16,20,()->click(16));
        details=button("",mid+8,y+h-94,x+w-mid-16,16,()->{steps=!steps;detailScroll=0;});
        refresh();
    }
    private ItemStack stack(int i) { return menu.getSlot(i).getItem(); }
    private List<Float> meta() {
        var d=stack(8).get(DataComponents.CUSTOM_MODEL_DATA);
        return d==null || d.floats().size()<9 ? List.of(-1f,0f,-1f,-1f,0f,0f,0f,1f,0f) : d.floats();
    }
    private int data(int n) { return meta().get(n).intValue(); }
    private int count() { return data(4); }
    private void refresh() {
        for(int i=0;i<tabs.length;i++)tabs[i].active=i!=data(5);
        prev.active=data(6)>0;next.active=data(6)+1<data(7);
        boolean ready=data(2)>0;
        if (!ready) steps=false;
        combine.active=ready && stack(16).is(Items.CONCRETE.lime()) && pending!=menu.getStateId();
        details.active=ready;
        details.setMessage(Component.literal(steps?"−  Back to Result":"+  Combination Steps"));
        clear.active=data(0)>=0 || count()>0;
    }
    @Override public void tick() { refresh(); }
    private List<Integer> gear() {
        List<Integer> result=new ArrayList<>();
        for (int i=27;i<63;i++) {
            ItemStack s=stack(i);
            if (s.getCount()==1 && !s.is(Items.ENCHANTED_BOOK) && s.getMaxStackSize()==1 && EnchantmentHelper.canStoreEnchantments(s)) result.add(i);
        }
        return result;
    }
    private List<String> enchants(ItemStack s) {
        var e=EnchantmentHelper.getEnchantmentsForCrafting(s);
        return e.keySet().stream().map(k->Enchantment.getFullname(k,e.getLevel(k)).getString()).sorted().toList();
    }
    private String fit(String s,int px) {
        return font.width(s)<=px ? s : font.plainSubstrByWidth(s,Math.max(0,px-8))+"…";
    }
    private void text(GuiGraphicsExtractor g,String s,int l,int t,int color) {g.text(font,s,l,t,color,false);}
    private void right(GuiGraphicsExtractor g,String s,int r,int t,int color) {text(g,s,r-font.width(s),t,color);}
    private boolean inside(double mx,double my,int l,int t,int r,int b) {return mx>=l && mx<r && my>=t && my<b;}
    private boolean hover(GuiGraphicsExtractor g,int l,int t,int r,int b) {return inside(g.mouseX(),g.mouseY(),l,t,r,b);}
    private void well(GuiGraphicsExtractor g,int l,int t,int r,int b) {
        g.fill(l-1,t-1,r+1,b+1,WHITE); g.fill(l-1,t-1,r,b,0xff454545); g.fill(l,t,r,b,DARK);
    }
    private void rail(GuiGraphicsExtractor g,int l,int t,int length,int visible,int size,int start) {
        if (size<=visible) return;
        int n=Math.max(6,length*visible/size), top=t+(length-n)*start/(size-visible);
        g.fill(l,t,l+3,t+length,0xff181820); g.fill(l,top,l+3,top+n,MUTED);
    }
    private int gearCols() {return (mid-x-16)/22;}
    private void left(GuiGraphicsExtractor g) {
        var gear=gear();
        gearScroll=Math.clamp(gearScroll,0,Math.max(0,gear.size()-gearCols()));

        int l=x+8,r=mid-6;
        text(g,"Choose Gear",l,y+9,INK);
        well(g,l,y+24,r,y+48);
        if (gear.isEmpty()) text(g,"No gear in inventory",l+5,y+32,MUTED);
        for(int i=0;i<gearCols() && i+gearScroll<gear.size();i++) {
            int slot=gear.get(i+gearScroll),a=l+2+i*22;
            int index=menu.getSlot(slot).getContainerSlot();
            int donor=meta().subList(9,meta().size()).indexOf((float)index);
            boolean selected=index==data(0), over=hover(g,a,y+26,a+20,y+46);
            g.fill(a,y+26,a+20,y+46,selected?0xff3d6751:donor>=0?0xff77472e:over?HOVER:0xff464650);
            if(selected || over)g.outline(a,y+26,20,20,selected?GREEN:WHITE);
            g.item(stack(slot),a+2,y+28);
            if(donor>=0)text(g,""+(donor+1),a+1,y+26,WHITE);
            if(over) g.setTooltipForNextFrame(font,stack(slot),g.mouseX(),g.mouseY());
        }
        if(gear.size()>gearCols()) text(g,"↕",r-7,y+32,MUTED);
        text(g,"Books",l,y+53,INK); right(g,"Inputs "+count()+" / 8",r,y+53,INK);
        int t=y+67,rh=rowHeight(); well(g,l,t,r,t+ROWS.length*rh);
        if(stack(ROWS[0]).isEmpty())text(g,"No books in this source",l+4,t+8,MUTED);
        for(int i=0;i<ROWS.length;i++) {
            ItemStack s=stack(ROWS[i]);
            var d=s.get(DataComponents.CUSTOM_MODEL_DATA);
            if(d==null || d.floats().size()<2 || d.strings().isEmpty())continue;
            int total=d.floats().get(0).intValue(),selected=d.floats().get(1).intValue();
            int a=t+i*rh,top=a+(rh-18)/2;
            boolean over=hover(g,l,a,r,a+rh);
            if(selected>0 || over)g.fill(l,a,r,a+rh-1,over?HOVER:0xff345646);
            if(selected>0)g.fill(l,a,l+2,a+rh-1,GREEN);
            g.item(s,l+4,top+1);
            text(g,fit(String.join(", ",enchants(s)),r-l-60),l+24,top,selected>0?GREEN:WHITE);
            text(g,fit(d.strings().getFirst(),r-l-60),l+24,top+10,MUTED);
            right(g,"×"+total,r-6,top,WHITE);
            right(g,selected>0?"− "+selected+" +":"+",r-6,top+10,selected>0?GREEN:BLUE);
            if(over) g.setTooltipForNextFrame(font,s,g.mouseX(),g.mouseY());
        }
        String label="Page "+(data(6)+1)+" / "+data(7);
        text(g,label,(l+r-font.width(label))/2,y+h-15,INK);
    }
    private List<String> lines() {
        if(data(2)<=0)return List.of();
        if(steps) return stack(8).get(DataComponents.CUSTOM_MODEL_DATA).strings();
        return enchants(stack(14));
    }
    private int visible() {return (h-134)/11;}
    private void result(GuiGraphicsExtractor g) {
        int l=mid+8,r=x+w-8,b=y+h;
        text(g,steps?"Combination Steps":"Final Item",l,y+9,INK);
        well(g,l,y+24,r,b-100);
        int price=data(2),available=data(1),direct=data(3);
        if(price>0) {
            var list=lines(); int start=y+30;
            if (!steps) {
                var s=stack(14);g.item(s,l+5,y+27);
                text(g,fit(s.getHoverName().getString(),r-l-33),l+26,y+31,WHITE);
                if(hover(g,l,y+24,r,y+45))g.setTooltipForNextFrame(font,s,g.mouseX(),g.mouseY());
                start+=17;
            }
            int max=visible()-(steps?0:2);
            detailScroll=Math.clamp(detailScroll,0,Math.max(0,list.size()-max));
            for(int i=0;i<max && detailScroll+i<list.size();i++) {
                String line=list.get(i+detailScroll);
                text(g,fit(line,r-l-15),l+6,start+i*11,steps?WHITE:BLUE);
                if(font.width(line)>r-l-15 && hover(g,l,start+i*11,r,start+i*11+11))g.setTooltipForNextFrame(Component.literal(line),g.mouseX(),g.mouseY());
            }
            rail(g,r-5,start,b-103-start,max,list.size(),detailScroll);
        } else {
            int top=y+32; boolean error=data(8)>0 || data(0)>=0 && count()>0;
            String message=error?stack(12).getHoverName().getString():data(0)<0?"Choose a piece of gear on the left.":"Right-click matching gear to add or remove it. Click books to add them.";
            if (data(0)>=0) {
                g.item(stack(10),l+5,y+28);text(g,fit(stack(10).getHoverName().getString(),r-l-34),l+26,y+32,WHITE);top+=20;
            }
            for(var line:font.split(Component.literal(message),r-l-12)) {
                if(top>b-111)break;
                g.text(font,line,l+6,top,error?RED:MUTED,false);top+=11;
            }
        }
        well(g,l,b-73,r,b-33);
        String[] names={"Cost","Have","Left"},vals={price>0?""+price:"–",""+available,price>0?""+(available-price):"–"};
        for(int i=0;i<3;i++) {
            int px=l+(r-l)*i/3+6;
            text(g,names[i],px,b-69,MUTED);text(g,vals[i],px,b-58,i==2?(available<price?RED:GREEN):WHITE);
        }
        String saving=price<0?"XP levels":direct<price?"No direct comparison":"Save "+(direct-price)+" vs. "+direct+" in order";
        text(g,fit(saving,r-l-8),l+5,b-45,direct>=price && price>0?GREEN:MUTED);
        if(hover(g,l,b-49,r,b-33)) g.setTooltipForNextFrame(Component.literal("Direct cost: apply one input at a time in selection order.\nOnly shown for a legal plan with the same enchantments."),g.mouseX(),g.mouseY());
        if(hover(g,l,b-27,r,b-7) && price>0)g.setTooltipForNextFrame(Component.literal(available<price?"Not enough levels.":"Consumes selected gear, books and levels. The anvil can break."),g.mouseX(),g.mouseY());
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g) {
        refresh();extractTransparentBackground(g);
        g.fill(x-1,y-22,x+w+1,y+h+1,0xff111111);g.fill(x,y-21,x+w,y+h,0xff555555);
        g.fill(x,y-21,x+w-2,y+h-2,WHITE);g.fill(x+2,y-19,x+w-2,y+h-2,PANEL);
        g.fill(mid,y+6,mid+1,y+h-6,0xff888888);g.fill(mid+1,y+6,mid+2,y+h-6,WHITE);
        int active=x+5+data(5)*(w-8)/3;
        g.fill(active,y,active+(w-8)/3-2,y+2,0xff39704a);
        left(g);result(g);super.extractRenderState(g);
    }
    @Override public boolean mouseScrolled(double mx,double my,double dx,double dy) {
        int d=dy>0?-1:1;
        if(mx>=mid)detailScroll+=d; else if(my<y+50)gearScroll+=d; else if(d>0?next.active:prev.active) click(d>0?17:9);
        return true;
    }
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice) {
        if (super.mouseClicked(e,twice))return true;
        if((!e.isLeftMouse() && !e.isRightMouse()) || e.x()<x+8 || e.x()>=mid-6)return false;
        int t=(int)e.y()-y, i=((int)e.x()-x-10)/22;
        if(t>=24 && t<48 && i>=0 && i<gearCols()) {
            var gear=gear();i+=gearScroll;
            if(i>=0 && i<gear.size())click(gear.get(i),e.isRightMouse()?1:0);
        } else if(t>=67 && t<67+ROWS.length*rowHeight()) {
            int row=ROWS[(t-67)/rowHeight()];
            if(stack(row).isEmpty()) return true;
            var meta=stack(row).get(DataComponents.CUSTOM_MODEL_DATA);
            boolean minus=meta!=null && meta.floats().size()>=2 && meta.floats().get(1)>0
                    && e.x()>mid-42 && e.x()<mid-27 && (t-67)%rowHeight()>=rowHeight()/2;
            click(row,minus || e.isRightMouse()?1:0);
        } else return false;
        detailScroll=0;return true;
    }
}
