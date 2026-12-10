package org.wrenchmask.app;

import java.util.*;
import javax.crypto.Cipher;
import javax.crypto.spec.SecretKeySpec;

/** Reimplemented from observed Shining Glasses protocol. No vendor binaries. */
public final class Protocol {
    public static final int W=36,H=12;
    public static final UUID SERVICE=UUID.fromString("0000fff0-0000-1000-8000-00805f9b34fb");
    public static final UUID COMMAND=UUID.fromString("d44bc439-abfd-45a2-b575-925416129600");
    public static final UUID DRAW=UUID.fromString("d44bc439-abfd-45a2-b575-92541612960b");
    public static byte[] clear() {
        return encrypt(new byte[]{6,83,77,86,69,87,1});
    }
    /** Commands used by Shining Glasses. Memory behavior needs hardware verification. */
    public static byte[] memoryProbe(int step) {
        switch (step) {
            case 0: return encrypt(new byte[]{6,83,77,86,69,87,2});
            case 1: return encrypt(new byte[]{5,73,77,65,71,0});
            case 2: return encrypt(new byte[]{4,80,76,65,89});
            case 3: return encrypt(new byte[]{6,83,77,86,69,87,3});
            default: throw new IllegalArgumentException("Memory test steps 0..3 only");
        }
    }
    public static byte[] exitEditorForPlayback() {
        return encrypt(new byte[]{6,83,77,86,69,87,0});
    }
    /** Vendor text-speed command. Its effect on DIY playback is unconfirmed. */
    public static byte[] playbackSpeedProbe(int value) {
        if (value < 1 || value > 100) throw new IllegalArgumentException("Speed 1..100 only");
        return encrypt(new byte[]{6,83,80,69,69,68,(byte)value});
    }
    private static byte[] encrypt(byte[] header) {
        try {
            byte[] key={(byte)0x32,(byte)0x67,(byte)0x2f,(byte)0x79,(byte)0x74,(byte)0xad,(byte)0x43,(byte)0x45,(byte)0x1d,(byte)0x9c,(byte)0x6c,(byte)0x89,(byte)0x4a,(byte)0x0e,(byte)0x87,(byte)0x64};
            byte[] p=new byte[16];System.arraycopy(header,0,p,0,header.length);
            Cipher c=Cipher.getInstance("AES/ECB/NoPadding"); c.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(key,"AES")); return c.doFinal(p);
        } catch(Exception e){throw new IllegalStateException(e);}
    }
    public static final class Write {
        public final boolean control;
        public final byte[] bytes;
        public final int delay;
        public Write(boolean c,byte[] b,int d){control=c;bytes=b;delay=d;}
    }
    public static List<Write> frame(boolean[] image,boolean fast,boolean reset) {
        List<Write> out=new ArrayList<>();
        out.add(new Write(true,clear(),fast&&!reset?60:350));
                List<Write> drawing = drawChanges(new boolean[W*H], image, fast, true);
        out.addAll(drawing);

        return out;
    }
    static List<Write> drawChanges(boolean[] before, boolean[] after, boolean fast, boolean replay) {
        List<Write> out = new ArrayList<>();
        List<byte[]> pixels=diff(before,after,replay);
        for(byte[] p:pixels)out.add(new Write(false,p,fast?3:8));
        return out;
    }
    public static List<byte[]> diff(boolean[] before,boolean[] after) {
        return diff(before, after, true);
    }
    private static List<byte[]> diff(boolean[] before, boolean[] after, boolean replay) {
        if(before.length!=W*H || after.length!=W*H) throw new IllegalArgumentException("36x12 required");
        List<byte[]> off=new ArrayList<>(),on=new ArrayList<>();
        for(boolean lit:new boolean[]{false,true}) {
            List<Integer> points=new ArrayList<>();
            for(int i=0;i<after.length;i++) if(before[i]!=after[i] && after[i]==lit) points.add(i);
            // Distribute consecutive updates across the display instead of scanning rows.
            Collections.sort(points,(a,b)->Integer.compare(Integer.reverse(a)>>>23,Integer.reverse(b)>>>23));
            for(int start=0;start<points.size();start+=8) {
                int count=Math.min(8,points.size()-start); byte[] p=new byte[20];
                p[0]=(byte)(count*2+3); p[1]=p[2]=p[3]=(byte)(lit?96:0);
                for(int j=0;j<count;j++){int i=points.get(start+j);p[4+j*2]=(byte)(i%W);p[5+j*2]=(byte)(i/W);}
                (lit?on:off).add(p);
            }
        }
        List<byte[]> pass=new ArrayList<>();
        for(int i=0;i<Math.max(off.size(),on.size());i++){
            // Light the new pixels before extinguishing the old ones.
            if(i<on.size())pass.add(on.get(i));
            if(i<off.size())pass.add(off.get(i));
        }
        if (!replay) return pass;
        // Idempotent replay repairs an isolated lost drawing packet.
        List<byte[]> out=new ArrayList<>(pass);
        out.addAll(pass);
        return out;
    }
}





