package br.com.petrick.fornalhastech.client;

import br.com.petrick.fornalhastech.FornalhasTech;
import br.com.petrick.fornalhastech.blockentity.TechFurnaceEntity;
import br.com.petrick.fornalhastech.menu.TechFurnaceMenu;
import br.com.petrick.fornalhastech.network.SetVisualColorPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public class TechFurnaceCustomizationScreen extends Screen {
    private static final Identifier TEX=Identifier.fromNamespaceAndPath(FornalhasTech.MODID,"textures/gui/tech_furnace_customization.png");
    private final TechFurnaceMenu menu;
    private int left,top;
    // 75% of the main screen's 14x14 button, rounded to an integer pixel size.
    private static final int RETURN_X=157, RETURN_Y=7, RETURN_WIDTH=11, RETURN_HEIGHT=11;
    private static final int[] SWATCHES = {0, 1, TechFurnaceEntity.COPPER_COLOR, 2, 3, 4, 5, 6};
    private boolean returning;
    private int returnTicks;
    public TechFurnaceCustomizationScreen(TechFurnaceMenu menu){super(Component.translatable("container.fornalhastech.customization"));this.menu=menu;}
    @Override protected void init(){left=(width-176)/2;top=(height-89)/2;}
    @Override public void render(GuiGraphics graphics,int mx,int my,float delta){
        graphics.blit(RenderPipelines.GUI_TEXTURED, TEX, left, top, 0, 0, 176, 89, 176, 89);
        int tier=menu.getCoreTier();
        graphics.fill(left+10,top+39,left+169,top+61,0xFFC6C6C6);
        for (int i = 0; i < SWATCHES.length; i++) {
            int color = SWATCHES[i];
            int x = swatchX(i);
            boolean copper = color == TechFurnaceEntity.COPPER_COLOR;
            // The atlas has no copper swatch. Use the black swatch's bevel.
            int textureX = copper ? 12 : 12 + color * 23;
            graphics.blit(RenderPipelines.GUI_TEXTURED, TEX, x, top+41, textureX, 41, 18, 18, 176, 89);
            if (copper) {
                graphics.fill(x+1, top+42, x+17, top+58, TechFurnaceScreen.COLORS[color]);
            }
            if (!TechFurnaceEntity.canUseColor(tier, color)) graphics.fill(x, top+41, x+18, top+59, 0xFF393939);
            if (color == menu.getVisualColorIndex()) frame(graphics,x,top+41,18,18,TechFurnaceScreen.COLORS[color]);
        }
        super.render(graphics,mx,my,delta);
        // Cover the old bitmap arrow and draw the same P control as the main GUI.
        graphics.fill(left+154,top+6,left+170,top+20,0xFFC6C6C6);
        neutralFrame(graphics,left+RETURN_X,top+RETURN_Y,RETURN_WIDTH,RETURN_HEIGHT);
        graphics.pose().pushMatrix();
        graphics.pose().translate(left+RETURN_X+RETURN_WIDTH/2.0F,top+RETURN_Y+RETURN_HEIGHT/2.0F);
        graphics.pose().scale(0.75F, 0.75F);
        graphics.drawString(font,"P",-font.width("P")/2,-font.lineHeight/2,0xFF17191B,false);
        graphics.pose().popMatrix();
        Component title=Component.translatable("container.fornalhastech.customization");
        graphics.drawString(font,title,left+(176-font.width(title))/2,top+8,0xFF111111,false);
        if(mx>=left+RETURN_X&&mx<left+RETURN_X+RETURN_WIDTH&&my>=top+RETURN_Y&&my<top+RETURN_Y+RETURN_HEIGHT)graphics.setTooltipForNextFrame(Component.literal("Voltar"),mx,my);
        else {
            int color = hoveredColor(mx, my);
            if (color >= 0) graphics.setTooltipForNextFrame(Component.literal(
                    TechFurnaceEntity.canUseColor(tier, color) ? "Selecionar cor" : "Bloqueada"), mx, my);
        }
    }
    private int swatchX(int position) { return left + 9 + position * 20; }

    private int hoveredColor(double x, double y) {
        if (y < top+41 || y >= top+59) return -1;
        for (int i = 0; i < SWATCHES.length; i++) {
            if (x >= swatchX(i) && x < swatchX(i)+18) return SWATCHES[i];
        }
        return -1;
    }

    private void frame(GuiGraphics graphics,int x,int y,int w,int h,int color){
        graphics.fill(x,y,x+w,y+1,color);
        graphics.fill(x,y+h-1,x+w,y+h,color);
        graphics.fill(x,y,x+1,y+h,color);
        graphics.fill(x+w-1,y,x+w,y+h,color);
    }
    private void neutralFrame(GuiGraphics graphics,int x,int y,int w,int h){
        graphics.fill(x,y,x+w,y+h,0xFF101010);
        graphics.fill(x+1,y+1,x+w-1,y+2,0xFFF0F0F0);
        graphics.fill(x+1,y+2,x+2,y+h-1,0xFFB8B8B8);
        graphics.fill(x+2,y+h-2,x+w-1,y+h-1,0xFF555555);
        graphics.fill(x+w-2,y+2,x+w-1,y+h-2,0xFF777777);
    }
    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fillGradient(0, 0, width, height, 0xC0101010, 0xD0101010);
    }

    @Override public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick){
        if(event.button()!=0)return super.mouseClicked(event,doubleClick);
        double x = event.x(), y = event.y();
        if(x>=left+RETURN_X&&x<left+RETURN_X+RETURN_WIDTH&&y>=top+RETURN_Y&&y<top+RETURN_Y+RETURN_HEIGHT){returnToMain();return true;}
        int color = hoveredColor(x, y);
        if (color >= 0) {
            if (TechFurnaceEntity.canUseColor(menu.getCoreTier(), color) && !returning) {
                returning = true;
                ClientPacketDistributor.sendToServer(new SetVisualColorPacket(menu.getBlockPos(), color));
            }
            return true;
        }
        return super.mouseClicked(event,doubleClick);
    }
    private void returnToMain(){
        Minecraft mc=Minecraft.getInstance();
        if(mc.player==null || mc.player.containerMenu!=menu){mc.setScreen(null);return;}
        if(!returning){returning=true;ClientPacketDistributor.sendToServer(new SetVisualColorPacket(menu.getBlockPos(),-1));}
    }
    @Override public boolean keyPressed(KeyEvent event){
        if(Minecraft.getInstance().options.keyInventory.matches(event)){returnToMain();return true;}
        return super.keyPressed(event);
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void tick(){
        Minecraft mc=Minecraft.getInstance();
        if(mc.player==null || mc.player.containerMenu!=menu)mc.setScreen(null);
        if(returning && ++returnTicks>=40){returning=false;returnTicks=0;}
    }
    @Override public void onClose(){returnToMain();}
}

