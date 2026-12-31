package ru.home.video;
import java.util.HashMap;
import java.util.Map;

public final class WidgetStyleTest {
    private static int n;
    private static void check(boolean b){n++;if(!b)throw new AssertionError("style check "+n);}
    public static void main(String[] args){
        WidgetStyle defaults=WidgetStyle.defaults();
        check(defaults.theme==0&&defaults.opacity==0&&defaults.volume&&defaults.eta&&defaults.graph
            &&defaults.counts&&defaults.stateColors&&defaults.greenAction);
        WidgetStyle legacy=new WidgetStyle(1,2,false,true,false,false,true,true);
        check(WidgetStyle.decode(null,legacy)==legacy);
        for(String invalid:new String[]{"","2:0:0:63","1:3:0:63","1:0:-1:63","1:0:0:64","1:x:0:63","1:0:0","1:0:0:-1","1:0:0:63:0"})
            check(WidgetStyle.decode(invalid,legacy)==legacy);
        for(int flags=0;flags<64;flags++){
            WidgetStyle s=new WidgetStyle(flags%3,(flags/3)%3,(flags&1)!=0,(flags&2)!=0,(flags&4)!=0,
                (flags&8)!=0,(flags&16)!=0,(flags&32)!=0);
            check(WidgetStyle.decode(s.key(),defaults).key().equals(s.key()));
        }
        check(new WidgetStyle(-1,4,true,true,true,true,true,true).theme==0);
        check(new WidgetStyle(-1,4,true,true,true,true,true,true).opacity==0);
        Map<String,String> store=new HashMap<>();
        String a=WidgetStyle.instanceKey(11),b=WidgetStyle.instanceKey(12);
        check(!a.equals(b));check(!a.equals("theme"));
        store.put(a,new WidgetStyle(2,1,true,false,false,true,false,false).key());
        store.put(b,legacy.key());
        check(WidgetStyle.decode(store.get(a),defaults).theme==2);
        check(WidgetStyle.decode(store.get(b),defaults).theme==1);
        store.put(a,defaults.key());
        check(WidgetStyle.decode(store.get(b),defaults).key().equals(legacy.key()));
        check(WidgetStyle.decode(store.get(a),legacy).key().equals(defaults.key()));
        store.remove(a);
        check(WidgetStyle.decode(store.get(a),legacy)==legacy);
        check(WidgetStyle.decode(store.get(b),defaults).key().equals(legacy.key()));
        boolean rejected=false;try{WidgetStyle.instanceKey(0);}catch(IllegalArgumentException e){rejected=true;}
        check(rejected);
        System.out.println("WidgetStyle: "+n+" checks passed");
    }
}
