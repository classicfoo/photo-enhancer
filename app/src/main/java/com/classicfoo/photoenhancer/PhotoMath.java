package com.classicfoo.photoenhancer;

public final class PhotoMath {
    private PhotoMath() {}
    public static final class Plan {
        public final boolean apply;
        public final double gamma, brightness, contrast, saturation, sharpness;
        public final String reason;
        public Plan(boolean apply, double gamma, double brightness, double contrast, double saturation, double sharpness, String reason) {
            this.apply=apply; this.gamma=bound(gamma,.55,1.35); this.brightness=bound(brightness,.8,1.35);
            this.contrast=bound(contrast,.75,1.35); this.saturation=bound(saturation,.65,1.4);
            this.sharpness=bound(sharpness,.75,1.8); this.reason=reason;
        }
    }
    static double bound(double v,double lo,double hi) {
        if(!Double.isFinite(v)||v<lo||v>hi) throw new IllegalArgumentException("Invalid enhancement parameter");
        return v;
    }
    static double clamp(double v,double lo,double hi){return Math.max(lo,Math.min(hi,v));}
    static int clip(double v){return (int)Math.round(clamp(v,0,255));}
    static double luma(int p){return .299*((p>>>16)&255)+.587*((p>>>8)&255)+.114*(p&255);}
    public static Plan auto(int[] pixels) {
        if(pixels.length==0) return new Plan(false,1,1,1,1,1,"No image");
        int[] hist=new int[256]; double sum=0;
        for(int p:pixels){int y=clip(luma(p));hist[y]++;sum+=y;}
        double mean=sum/pixels.length;
        int low=quantile(hist,pixels.length,.1),high=quantile(hist,pixels.length,.9);
        double gamma=mean<115?clamp(1-(115-mean)/260,.65,1):mean>165?clamp(1+(mean-165)/400,1,1.13):1;
        double con=high-low<120?1.09:1.02;
        if(high>245) con=Math.min(con,1.01);
        double saturation=1.04;
        if(mean>=115&&mean<=165&&high-low>=150) return new Plan(false,1,1,1,1,1,"Already well balanced");
        return new Plan(true,gamma,1,con,saturation,1.08,mean<115?"Lifted shadows and balanced contrast":"Balanced tone and colour");
    }
    static int quantile(int[] h,int n,double q){int total=0;for(int i=0;i<256;i++){total+=h[i];if(total>=n*q)return i;}return 255;}
    public static int[] lut(Plan p,double midpoint) {
        int[] a=new int[256];
        for(int i=0;i<256;i++){double v=Math.pow(i/255.0,p.gamma)*255*p.brightness;a[i]=clip(midpoint+(v-midpoint)*p.contrast);}
        return a;
    }
    public static int tone(int pix,int[] lut,double saturation){
        int r=lut[(pix>>>16)&255],g=lut[(pix>>>8)&255],b=lut[pix&255];
        double y=.299*r+.587*g+.114*b;
        return (pix&0xff000000)|(clip(y+(r-y)*saturation)<<16)|(clip(y+(g-y)*saturation)<<8)|clip(y+(b-y)*saturation);
    }
    public static int sharpen(int c,int l,int r,int u,int d,double factor){
        if(factor==1) return c;
        int out=c&0xff000000;
        for(int sh=0;sh<=16;sh+=8){double v=(c>>>sh)&255;
            double avg=(((l>>>sh)&255)+((r>>>sh)&255)+((u>>>sh)&255)+((d>>>sh)&255))/4.0;
            out|=clip(v+(v-avg)*(factor-1)*.6)<<sh;}
        return out;
    }
}
