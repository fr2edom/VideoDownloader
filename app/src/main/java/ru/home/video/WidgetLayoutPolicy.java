package ru.home.video;

/** Conservative fit using the host's minimum dimensions and current font scale.
 * The user's options are never overwritten when a field is temporarily hidden. */
final class WidgetLayoutPolicy {
    final boolean compact,title,counts,volume,eta,graph,libraryCount;
    final boolean twoLineControl;
    private WidgetLayoutPolicy(boolean compact,boolean title,boolean counts,boolean volume,
            boolean eta,boolean graph,boolean libraryCount,boolean twoLineControl){
        this.compact=compact;this.title=title;this.counts=counts;this.volume=volume;
        this.eta=eta;this.graph=graph;this.libraryCount=libraryCount;this.twoLineControl=twoLineControl;
    }
    static WidgetLayoutPolicy of(String kind,int width,int height,float fontScale){
        float scale=Float.isFinite(fontScale)?Math.max(1f,fontScale):1f;
        int w=(int)(Math.max(0,width)/scale),h=(int)(Math.max(0,height)/scale);
        switch(kind){
            case "DETAIL":return new WidgetLayoutPolicy(w<260||h<125,h>=108,w>=175&&h>=125,
                w>=220&&h>=134,w>=220&&h>=148,false,false,false);
            case "MINI":return new WidgetLayoutPolicy(w<135||h<130,h>=105,w>=100&&h>=116,
                w>=105&&h>=134,w>=105&&h>=156,false,false,false);
            case "SPEED":return new WidgetLayoutPolicy(w<125||h<52,h>=48,false,false,false,
                w>=103&&h>=68,false,false);
            case "PROGRESS":return new WidgetLayoutPolicy(w<250||h<52,w>=160,false,
                w>=205&&h>=50,w>=245&&h>=54,false,false,false);
            case "CONTROLS":return new WidgetLayoutPolicy(w<110||h<48,false,false,false,false,
                false,false,w>=100&&h>=48);
            case "ADD":return new WidgetLayoutPolicy(w<230||h<48,false,false,false,false,
                false,false,false);
            case "LIBRARY":return new WidgetLayoutPolicy(w<118||h<52,true,false,false,false,
                false,w>=95&&h>=48,false);
            default:throw new IllegalArgumentException("Unknown widget kind");
        }
    }
    String key(){
        int bits=(compact?1:0)|(title?2:0)|(counts?4:0)|(volume?8:0)|(eta?16:0)
            |(graph?32:0)|(libraryCount?64:0)|(twoLineControl?128:0);
        return Integer.toString(bits);
    }
}
