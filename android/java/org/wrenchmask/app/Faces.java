package org.wrenchmask.app;

/** Final-size pixel artwork. No bitmap shrinking: thick strokes stay legible. */
public final class Faces {
 public static boolean[] pattern(int id){
  if(id<0||id>20)throw new IllegalArgumentException("Unknown face");
  boolean[] p=new boolean[432];
  if(id==15){
   boolean[] joy=pattern(1);
   for(int origin:new int[]{4,23})for(int y=0;y<9;y++)for(int x=0;x<9;x++)if(joy[(y+1)*36+origin+x]){
    int nx=origin==4?8-y:y,ny=origin==4?x:8-x;
    pixel(p,origin+nx,1+ny);
   }
   return p;
  }
  for(int origin:new int[]{4,23}){
   boolean left=origin==4;
   if(id==0)rect(p,origin,5,9,2);
   if(id==1){stroke(p,origin,2,0,6,4,0);stroke(p,origin,2,4,0,8,6);}
   if(id==2||id==4){boolean down=id==2?left:!left;stroke(p,origin,1,0,down?0:8,8,down?8:0);}
   if(id==3)ring(p,origin,1,4,4,left?4:2.8,left?2.2:1.1);
   if(id==5)glyph(p,origin,1,new String[]{"110000011","111000111","011101110","001111100","000111000","001111100","011101110","111000111","110000011"});
   if(id==6){if(left)rect(p,origin,5,9,2);else ring(p,origin,1,4,4,4,2.2);}
   if(id==7)ring(p,origin,1,4,4,4,2.2);
   if(id==8)glyph(p,origin,1,new String[]{"001111100","011000110","110111011","110101011","110111111","110011110","110000000","011000110","001111100"});
   if(id==9)glyph(p,origin,1,new String[]{"001100110","001100110","111111111","111111111","001100110","111111111","111111111","001100110","001100110"});
   if(id==10){if(left)glyph(p,origin,4,new String[]{"001100011","011110111","111111110","110011100"});else{stroke(p,origin,2,0,6,4,0);stroke(p,origin,2,4,0,8,6);}}
   if(id==11)glyph(p,origin+2,3,new String[]{"10101","01110","11111","01110","10101"});
   if(id==12){rect(p,origin,3,9,2);rect(p,origin,7,9,2);}
   if(id==13)glyph(p,origin+1,1,new String[]{"0011100","0111110","1100011","1100011","0111111","0011011","0000011","0000110","0111100"});
   if(id==14)rect(p,origin+3,5,3,3);

   if(id==16){int x=left?4:23;glyph(p,x,1,new String[]{"001111100","011000110","110000011","000001110","000111100","000110000","000000000","000110000","000110000"});}
   if(id==17)glyph(p,origin,1,new String[]{"111111111","111111111","000001110","000011100","000111000","001110000","011100000","111111111","111111111"});
   if(id==18){rect(p,origin+3,2,3,2);rect(p,origin+3,6,3,2);rect(p,origin+2,8,3,2);}
   if(id==20){
    int x=origin-1;
    glyph(p,x,2,new String[]{"00011","00110","01100","11000","01100","00110","00011"});
    glyph(p,x+6,2,new String[]{"11110","00011","00011","01110","00011","00011","11110"});
   }
  }
  // Preserve the exclamation marks the user liked, pixel for pixel.
  if(id==19)for(int origin:new int[]{1,21})for(int y=0;y<12;y++)if(y<8||y>=10)for(int x=5;x<=8;x++)
   pixel(p,origin+1+(int)Math.round(x*10.0/13.0),1+(int)Math.round(y*8.0/11.0));
  return p;
 }
 static void pixel(boolean[] p,int x,int y){if(x>=0&&x<36&&y>=0&&y<12)p[y*36+x]=true;}
 static void rect(boolean[] p,int x,int y,int w,int h){for(int j=0;j<h;j++)for(int i=0;i<w;i++)pixel(p,x+i,y+j);}
 static void glyph(boolean[] p,int x,int y,String[] rows){for(int j=0;j<rows.length;j++)for(int i=0;i<rows[j].length();i++)if(rows[j].charAt(i)=='1')pixel(p,x+i,y+j);}
 static void ring(boolean[] p,int ox,int oy,double cx,double cy,double outer,double inner){for(int y=0;y<9;y++)for(int x=0;x<9;x++){double d=Math.hypot(x-cx,y-cy);if(d<=outer+.15&&d>=inner)pixel(p,ox+x,oy+y);}}
 static void stroke(boolean[] p,int ox,int oy,int x0,int y0,int x1,int y1){
  double dx=x1-x0,dy=y1-y0,len=dx*dx+dy*dy;
  for(int y=0;y<9;y++)for(int x=0;x<9;x++){
   double t=len==0?0:Math.max(0,Math.min(1,((x-x0)*dx+(y-y0)*dy)/len));
   if(Math.hypot(x-x0-t*dx,y-y0-t*dy)<=.82)pixel(p,ox+x,oy+y);
  }
 }
 public static void line(boolean[] p,int x0,int y0,int x1,int y1){int dx=Math.abs(x1-x0),sx=x0<x1?1:-1,dy=-Math.abs(y1-y0),sy=y0<y1?1:-1,e=dx+dy;while(true){pixel(p,x0,y0);if(x0==x1&&y0==y1)break;int e2=e*2;if(e2>=dy){e+=dy;x0+=sx;}if(e2<=dx){e+=dx;y0+=sy;}}}
}



