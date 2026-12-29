import br.com.petrick.fornalhastech.block.FurnaceLightLevel;
public class FurnaceLightLevelTest {
 public static void main(String[] args) {
  for (int appearance=0; appearance<=6; appearance++) {
   boolean colored=appearance>0;
   int off=FurnaceLightLevel.get(appearance,false);
   int on=FurnaceLightLevel.get(appearance,true);
   int expectedOn=colored?15:10;
   if(off!=0 || on!=expectedOn) throw new AssertionError("appearance="+appearance+" got "+off+"/"+on);
  }
  System.out.println("PASS: idle furnaces cast no light; burning furnaces retain light levels 10 and 15.");
 }
}
