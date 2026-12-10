import org.wrenchmask.app.*;
import java.util.*;
public class RecoveryCheck {
 static void check(boolean c,String m){if(!c)throw new AssertionError(m);}
 public static void main(String[] args){
  for(boolean fast:new boolean[]{false,true})for(boolean reset:new boolean[]{false,true})for(int face=0;face<21;face++){
   List<Protocol.Write> plan=Protocol.frame(Faces.pattern(face),fast,reset);
   check(plan.get(0).control,"First operation enters editor");check(Arrays.equals(plan.get(0).bytes,Protocol.clear()),"Only known clear command");
   boolean[] screen=new boolean[432];int controls=0;
   for(Protocol.Write w:plan){if(w.control){controls++;check(Arrays.equals(w.bytes,Protocol.clear()),"No brightness or factory command");}else{int n=((w.bytes[0]&255)-3)/2;check(w.bytes.length==20&&n>=1&&n<=8,"Pixel format");for(int i=0;i<n;i++)screen[(w.bytes[5+2*i]&255)*36+(w.bytes[4+2*i]&255)]=(w.bytes[1]&255)>0;}}
   check(controls==1,"Exactly one control command");check(Arrays.equals(screen,Faces.pattern(face)),"Full expression survives final packet");
  }
  System.out.println("Passed 84 recovery frame plans: clear first, pixels only afterward, no brightness command, final bitmap matches.");
 }
}
