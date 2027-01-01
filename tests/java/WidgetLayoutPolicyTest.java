package ru.home.video;

public final class WidgetLayoutPolicyTest {
    private static int n;
    private static void check(boolean value){n++;if(!value)throw new AssertionError("widget layout "+n);}
    private static WidgetLayoutPolicy fit(String kind,int w,int h,float font){
        return WidgetLayoutPolicy.of(kind,w,h,font);
    }
    public static void main(String[] args){
        WidgetLayoutPolicy d=fit("DETAIL",320,190,1);
        check(d.title&&d.counts&&d.volume&&d.eta&&!d.compact);
        WidgetLayoutPolicy small=fit("DETAIL",250,140,1.4f);
        check(small.compact&&!small.counts&&!small.volume&&!small.eta);
        check(!small.key().equals(d.key()));
        WidgetLayoutPolicy restored=fit("DETAIL",320,190,1);
        check(restored.key().equals(d.key()));
        WidgetLayoutPolicy m=fit("MINI",160,175,1);
        check(m.title&&m.counts&&m.volume&&m.eta);
        WidgetLayoutPolicy mn=fit("MINI",110,140,1.3f);
        check(mn.compact&&!mn.volume&&!mn.eta);
        check(fit("MINI",110,140,1).counts);
        check(!fit("MINI",100,110,1).counts);
        check(!fit("SPEED",110,52,1).graph);
        check(fit("SPEED",150,80,1).graph);
        check(!fit("SPEED",150,80,1.5f).graph);
        check(!fit("SPEED",90,100,1).graph);
        WidgetLayoutPolicy p=fit("PROGRESS",300,70,1);
        check(p.title&&p.volume&&p.eta&&!p.compact);
        check(!fit("PROGRESS",150,55,1).title);
        check(!fit("PROGRESS",250,40,1).volume);
        check(!fit("PROGRESS",220,60,1).eta);
        check(fit("PROGRESS",250,52,1).volume);
        check(!fit("PROGRESS",250,52,1).eta);
        check(fit("CONTROLS",120,65,1).twoLineControl);
        check(!fit("CONTROLS",110,48,1.5f).twoLineControl);
        check(!fit("ADD",300,60,1).compact);
        check(fit("ADD",250,56,1.3f).compact);
        check(fit("LIBRARY",120,56,1).libraryCount);
        check(!fit("LIBRARY",120,56,1.5f).libraryCount);
        check(!fit("LIBRARY",120,40,1).libraryCount);
        check(fit("LIBRARY",180,80,1.5f).libraryCount);
        check(fit("DETAIL",320,190,Float.NaN).key().equals(d.key()));
        check(fit("DETAIL",320,190,0).key().equals(d.key()));
        check(!fit("DETAIL",-1,-1,1).title);
        for(String kind:new String[]{"DETAIL","MINI","SPEED","PROGRESS","CONTROLS","ADD","LIBRARY"}){
            WidgetLayoutPolicy low=fit(kind,100,40,1.5f);
            WidgetLayoutPolicy high=fit(kind,360,240,1f);
            check(low.compact);
            check(!high.compact);
            check(!low.key().isEmpty()&&!high.key().isEmpty());
        }
        check(QueueWidgetPolicy.sampleDue(-1,1,true,1,false));
        check(!QueueWidgetPolicy.sampleDue(100,5099,true,1,false));
        check(!QueueWidgetPolicy.sampleDue(100,10099,true,1,false));
        check(QueueWidgetPolicy.sampleDue(100,10100,true,1,false));
        check(QueueWidgetPolicy.sampleDue(100,5100,true,1,true));
        check(!QueueWidgetPolicy.sampleDue(100,100000,false,1,false));
        check(!QueueWidgetPolicy.sampleDue(100,100000,true,0,false));
        System.out.println("WidgetLayoutPolicy: "+n+" checks passed");
    }
}
