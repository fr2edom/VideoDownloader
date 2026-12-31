package ru.home.video;

/** Immutable, Android-independent configuration value. One serialized value per widget id. */
class WidgetStyle {
    final int theme, opacity;
    final boolean volume, eta, graph, counts, stateColors, greenAction;
    WidgetStyle(int theme,int opacity,boolean volume,boolean eta,boolean graph,
                boolean counts,boolean stateColors,boolean greenAction){
        this.theme=normalize(theme);this.opacity=normalize(opacity);
        this.volume=volume;this.eta=eta;this.graph=graph;this.counts=counts;
        this.stateColors=stateColors;this.greenAction=greenAction;
    }
    private static int normalize(int v){return v>=0&&v<3?v:0;}
    static WidgetStyle defaults(){return new WidgetStyle(0,0,true,true,true,true,true,true);}
    static String instanceKey(int id){
        if(id<=0)throw new IllegalArgumentException("Invalid widget id");
        return "instance:"+id;
    }
    String key(){
        int flags=(volume?1:0)|(eta?2:0)|(graph?4:0)|(counts?8:0)|(stateColors?16:0)|(greenAction?32:0);
        return "1:"+theme+":"+opacity+":"+flags;
    }
    static WidgetStyle decode(String raw,WidgetStyle fallback){
        if(raw==null)return fallback;
        try{
            String[] p=raw.split(":",-1);
            if(p.length!=4||!"1".equals(p[0]))return fallback;
            int t=Integer.parseInt(p[1]),o=Integer.parseInt(p[2]),f=Integer.parseInt(p[3]);
            if(t<0||t>2||o<0||o>2||f<0||f>63)return fallback;
            return new WidgetStyle(t,o,(f&1)!=0,(f&2)!=0,(f&4)!=0,(f&8)!=0,(f&16)!=0,(f&32)!=0);
        }catch(NumberFormatException e){return fallback;}
    }
}
