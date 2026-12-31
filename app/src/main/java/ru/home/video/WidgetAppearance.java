package ru.home.video;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.RadioButton;
import android.widget.ScrollView;
import android.widget.TextView;

/** Settings shared by the five launcher variants. Only read on render. */
final class WidgetAppearance {
    private static SharedPreferences prefs(Context c){return c.getSharedPreferences("widget_appearance",Context.MODE_PRIVATE);}
    final int theme, opacity;
    final boolean volume, eta, graph, counts, stateColors;
    WidgetAppearance(Context c){
        SharedPreferences p=prefs(c);
        theme=normalize(p.getInt("theme",0),3);
        opacity=normalize(p.getInt("opacity",0),3);
        volume=p.getBoolean("volume",true);eta=p.getBoolean("eta",true);
        graph=p.getBoolean("graph",true);counts=p.getBoolean("counts",true);
        stateColors=p.getBoolean("stateColors",true);
    }
    private static int normalize(int v,int size){return v>=0&&v<size?v:0;}
    String key(){return theme+":"+opacity+":"+volume+":"+eta+":"+graph+":"+counts+":"+stateColors;}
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
    private static RadioGroup choices(Context c,LinearLayout body,String heading,String[] labels,int current){
        TextView title=new TextView(c);title.setText(heading);title.setTextSize(15);body.addView(title);
        RadioGroup group=new RadioGroup(c);group.setOrientation(RadioGroup.VERTICAL);
        for(int i=0;i<labels.length;i++){
            RadioButton b=new RadioButton(c);b.setId(android.view.View.generateViewId());b.setText(labels[i]);group.addView(b);
        }
        group.check(group.getChildAt(current).getId());body.addView(group);return group;
    }
    private static CheckBox check(Context c,LinearLayout body,String label,boolean checked){
        CheckBox b=new CheckBox(c);b.setText(label);b.setChecked(checked);body.addView(b);return b;
    }
    static void show(Context c){
        WidgetAppearance a=new WidgetAppearance(c);
        ScrollView scroll=new ScrollView(c);
        LinearLayout body=new LinearLayout(c);body.setOrientation(LinearLayout.VERTICAL);
        int inset=(int)(16*c.getResources().getDisplayMetrics().density+0.5f);
        body.setPadding(inset,inset,inset,inset);scroll.addView(body);
        RadioGroup theme=choices(c,body,"Тема",new String[]{"Тёмная","Светлая","AMOLED"},a.theme);
        RadioGroup opacity=choices(c,body,"Непрозрачность фона",new String[]{"100%","85%","65%"},a.opacity);
        CheckBox volume=check(c,body,"Объём загрузки",a.volume);
        CheckBox eta=check(c,body,"Оставшееся время",a.eta);
        CheckBox counts=check(c,body,"Количество заданий",a.counts);
        CheckBox graph=check(c,body,"График суммарной скорости",a.graph);
        CheckBox colors=check(c,body,"Цветовая индикация состояния",a.stateColors);
        new AlertDialog.Builder(c).setTitle("Виджеты VidLode").setView(scroll)
            .setNegativeButton("Отмена",null)
            .setNeutralButton("По умолчанию",(d,w)->{prefs(c).edit().clear().apply();QueueWidget.request(c);})
            .setPositiveButton("Сохранить",(d,w)->{
                prefs(c).edit().putInt("theme",theme.indexOfChild(theme.findViewById(theme.getCheckedRadioButtonId())))
                    .putInt("opacity",opacity.indexOfChild(opacity.findViewById(opacity.getCheckedRadioButtonId())))
                    .putBoolean("volume",volume.isChecked()).putBoolean("eta",eta.isChecked())
                    .putBoolean("counts",counts.isChecked()).putBoolean("graph",graph.isChecked())
                    .putBoolean("stateColors",colors.isChecked()).apply();
                QueueWidget.request(c);
            }).show();
    }
}
