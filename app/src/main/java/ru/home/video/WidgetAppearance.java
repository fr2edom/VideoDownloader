package ru.home.video;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.widget.Toast;

/** Each launcher instance has its own persistent style; old global values are read-only defaults. */
final class WidgetAppearance extends WidgetStyle {
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("widget_appearance",Context.MODE_PRIVATE);}
    private WidgetAppearance(WidgetStyle s){
        super(s.theme,s.opacity,s.volume,s.eta,s.graph,s.counts,s.stateColors,s.greenAction);
    }
    private static WidgetStyle legacy(SharedPreferences p){
        return new WidgetStyle(p.getInt("theme",0),p.getInt("opacity",0),
            p.getBoolean("volume",true),p.getBoolean("eta",true),p.getBoolean("graph",true),
            p.getBoolean("counts",true),p.getBoolean("stateColors",true),true);
    }
    static WidgetAppearance read(Context c,int id){
        SharedPreferences p=prefs(c);
        return new WidgetAppearance(WidgetStyle.decode(p.getString(instanceKey(id),null),legacy(p)));
    }
    static boolean save(Context c,int id,WidgetStyle style){
        return prefs(c).edit().putString(instanceKey(id),style.key()).commit();
    }
    static void remove(Context c,int id){
        if(id>0)prefs(c).edit().remove(instanceKey(id)).apply();
    }
    int primary(){return theme==1?0xff151515:0xfff4f4f4;}
    int secondary(){return theme==1?0xff313131:0xffd0d0d0;}
    int accent(QueueWidgetPolicy.Tone tone){
        if(!stateColors)return theme==1?0xff3d6900:0xffa8d85b;
        switch(tone){
            case ACTIVE:return theme==1?0xff0055a4:0xff82bfff;
            case PAUSED:return theme==1?0xff795100:0xfff4c856;
            case COMPLETE:return theme==1?0xff3d6900:0xffa8d85b;
            case ERROR:return theme==1?0xffa61919:0xffff8282;
            case WAITING:return secondary();
            default:return primary();
        }
    }
    int background(){
        int[][] ids={{R.drawable.widget_queue_background,R.drawable.widget_dark_85,R.drawable.widget_dark_65},
            {R.drawable.widget_light_100,R.drawable.widget_light_85,R.drawable.widget_light_65},
            {R.drawable.widget_black_100,R.drawable.widget_black_85,R.drawable.widget_black_65}};
        return ids[theme][opacity];
    }
    int actionBackground(){
        if(!greenAction)return background();
        return new int[]{R.drawable.widget_queue_action,R.drawable.widget_action_85,R.drawable.widget_action_65}[opacity];
    }
    int actionText(){return greenAction?0xff121212:primary();}

    // Fallback for hosts that do not expose the native reconfigure command.
    static void show(Context c){
        QueueWidget.Target[] targets=QueueWidget.configurationTargets(c);
        if(targets.length==0){Toast.makeText(c,"Сначала добавьте виджет на рабочий стол",Toast.LENGTH_LONG).show();return;}
        String[] names=new String[targets.length];
        for(int i=0;i<targets.length;i++)names[i]=targets[i].kind.title()+" · № "+targets[i].id;
        new AlertDialog.Builder(c).setTitle("Настроить виджет")
            .setItems(names,(d,index)->{
                Intent intent=new Intent(c,WidgetConfigActivity.class)
                    .setAction(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,targets[index].id);
                c.startActivity(intent);
            }).setNegativeButton("Отмена",null).show();
    }
}
