import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import javax.imageio.ImageIO;
public class Icon {
    public static void main(String[] args) throws Exception {
        File dir = new File("build/dbInsight.iconset");
        dir.mkdirs();
        for (int base : new int[]{16,32,128,256,512}) for(int scale : new int[]{1,2}) {
            int n=base*scale;
            BufferedImage image=new BufferedImage(n,n, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g=image.createGraphics();
            g.scale(n/512.,n/512.);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
            g.setPaint(new GradientPaint(0,0,new Color(0x293655),400,500,new Color(0x10172d)));
            g.fillRoundRect(30,30,452,452,106,106);
            for (int i=2;i>=0;i--) {
                int y=185+i*73;
                g.setColor(new Color(new int[]{0x5ce4c1,0xa69bff,0x765ced}[i]));
                g.fillPolygon(new int[]{256,410,256,102},new int[]{y-84,y,y+84,y},4);
                g.setColor(new Color(0x151f36));
                g.setStroke(new BasicStroke(15));
                g.drawPolyline(new int[]{94,256,418},new int[]{y-4,y+86,y-4},3);
            }
            g.dispose();
            ImageIO.write(image,"png",new File(dir,"icon_"+base+"x"+base+(scale==2?"@2x":"")+".png"));
        }
    }
}
