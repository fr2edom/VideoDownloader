package ru.home.video;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.Switch;
import android.content.res.ColorStateList;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Configuration activity invoked by the launcher for one bound widget. */
public final class WidgetConfigActivity extends Activity {
    private int widgetId=AppWidgetManager.INVALID_APPWIDGET_ID;
    private QueueWidget.Kind kind;
    private WidgetStyle initial;
    private RadioGroup theme,opacity;
    private Switch volume,eta,graph,counts,colors,green;

    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        widgetId=getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,AppWidgetManager.INVALID_APPWIDGET_ID);
        setResult(RESULT_CANCELED,result());
        kind=QueueWidget.kindForId(this,widgetId);
        if(kind==null){finish();return;}
        initial=WidgetAppearance.read(this,widgetId);
        WidgetStyle draft=saved==null?initial:WidgetStyle.decode(saved.getString("draft"),initial);
        setTitle("Настройки виджета");
        LinearLayout root=BrandUi.column(this);root.setBackgroundColor(BrandUi.BACKGROUND);BrandUi.insets(root);
        root.addView(BrandUi.header(this,"Настройки виджета"));
        // Keep save/cancel reachable while scrolling in landscape and at large font scales.
        ScrollView scroll=new ScrollView(this);
        LinearLayout body=BrandUi.column(this);
        int inset=dp(12);body.setPadding(inset,inset,inset,inset);scroll.addView(body);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        TextView title=BrandUi.text(this,kind.title(),18,BrandUi.TEXT,true);
        title.setPadding(dp(4),0,dp(4),dp(12));body.addView(title);
        LinearLayout appearance=BrandUi.card(this,body);
        BrandUi.heading(this,appearance,"Оформление");
        theme=choices(appearance,"Тема",new String[]{"Тёмная","Светлая","AMOLED"},draft.theme);
        opacity=choices(appearance,"Непрозрачность фона",new String[]{"100%","85%","65%"},draft.opacity);
        if(!kind.home()&&kind!=QueueWidget.Kind.CONTROLS){
            LinearLayout display=BrandUi.card(this,body);
            BrandUi.heading(this,display,"Отображение");
            if(kind.progress){
                volume=check(display,"Объём загрузки",draft.volume);
                eta=check(display,"Оставшееся время",draft.eta);
            }
            if(kind.counts)counts=check(display,"Количество заданий",draft.counts);
            if(kind==QueueWidget.Kind.SPEED)graph=check(display,"График суммарной скорости",draft.graph);
            if(kind!=QueueWidget.Kind.CONTROLS)colors=check(display,"Цветовая индикация состояния",draft.stateColors);
        }
        if(kind==QueueWidget.Kind.LIBRARY){
            LinearLayout display=BrandUi.card(this,body);
            BrandUi.heading(this,display,"Отображение");
            counts=check(display,"Количество записей",draft.counts);
        }
        if(kind.action||kind==QueueWidget.Kind.ADD){
            LinearLayout control=BrandUi.card(this,body);
            BrandUi.heading(this,control,"Управление");
            green=check(control,"Фирменная зелёная кнопка",draft.greenAction);
            TextView note=BrandUi.text(this,"Если отключено, цвет кнопки соответствует выбранной теме.",12,BrandUi.MUTED,false);
            note.setPadding(0,dp(4),0,0);control.addView(note);
        }
        if(kind.progress||kind.counts||kind==QueueWidget.Kind.SPEED||kind==QueueWidget.Kind.LIBRARY){
            TextView fitNote=BrandUi.text(this,"При уменьшении виджета дополнительные показатели скрываются. Увеличьте размер, чтобы вернуть их.",12,BrandUi.MUTED,false);
            fitNote.setPadding(dp(4),0,dp(4),dp(10));body.addView(fitNote);
        }
        Button reset=BrandUi.button(this,"По умолчанию",R.drawable.ui_refresh,false);body.addView(reset);
        reset.setOnClickListener(v->applyToForm(WidgetStyle.defaults()));
        BrandUi.divider(this,root);
        Button cancel=BrandUi.button(this,"Отмена",R.drawable.ui_close,false);
        Button save=BrandUi.button(this,"Сохранить",0,true);
        LinearLayout actions=BrandUi.actions(this,cancel,save);actions.setBackgroundColor(BrandUi.HEADER);
        actions.setPadding(inset,dp(8),inset,dp(8));root.addView(actions,new LinearLayout.LayoutParams(-1,-2));
        cancel.setOnClickListener(v->finish());
        save.setOnClickListener(v->save());
        setContentView(root);root.requestApplyInsets();
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private Intent result(){return new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,widgetId);}
    private RadioGroup choices(LinearLayout body,String heading,String[] labels,int current){
        TextView label=BrandUi.text(this,heading,14,BrandUi.MUTED,false);
        label.setPadding(0,dp(6),0,dp(8));body.addView(label);
        android.content.res.Configuration config=getResources().getConfiguration();
        boolean stacked=config.screenWidthDp<320||config.fontScale>=1.35f;
        RadioGroup group=new RadioGroup(this);group.setOrientation(stacked?RadioGroup.VERTICAL:RadioGroup.HORIZONTAL);
        for(int i=0;i<labels.length;i++){
            RadioButton button=BrandUi.choice(this,labels[i]);
            RadioGroup.LayoutParams params=new RadioGroup.LayoutParams(stacked?-1:0,-2,stacked?0:1);
            if(i>0){if(stacked)params.topMargin=dp(6);else params.leftMargin=dp(6);}
            group.addView(button,params);
        }
        group.check(group.getChildAt(current).getId());body.addView(group);return group;
    }
    private Switch check(LinearLayout body,String label,boolean checked){
        Switch b=new Switch(this);b.setText(label);b.setTextSize(14);b.setTextColor(BrandUi.TEXT);
        b.setChecked(checked);b.setShowText(false);b.setMinHeight(dp(48));b.setSwitchPadding(dp(12));
        b.setPadding(0,dp(8),0,dp(8));
        int[][] states={{android.R.attr.state_checked},{}};
        b.setThumbTintList(new ColorStateList(states,new int[]{BrandUi.PRIMARY,BrandUi.MUTED}));
        b.setTrackTintList(new ColorStateList(states,new int[]{0xff4a652a,0xff484848}));
        if(body.getChildCount()>1)BrandUi.divider(this,body);
        body.addView(b,new LinearLayout.LayoutParams(-1,-2));return b;
    }
    private static int selection(RadioGroup g){return g.indexOfChild(g.findViewById(g.getCheckedRadioButtonId()));}
    private static boolean checked(Switch b,boolean fallback){return b==null?fallback:b.isChecked();}
    private WidgetStyle draft(){
        return new WidgetStyle(selection(theme),selection(opacity),
            checked(volume,initial.volume),checked(eta,initial.eta),checked(graph,initial.graph),
            checked(counts,initial.counts),checked(colors,initial.stateColors),checked(green,initial.greenAction));
    }
    private void applyToForm(WidgetStyle s){
        theme.check(theme.getChildAt(s.theme).getId());opacity.check(opacity.getChildAt(s.opacity).getId());
        if(volume!=null)volume.setChecked(s.volume);
        if(eta!=null)eta.setChecked(s.eta);
        if(graph!=null)graph.setChecked(s.graph);
        if(counts!=null)counts.setChecked(s.counts);
        if(colors!=null)colors.setChecked(s.stateColors);
        if(green!=null)green.setChecked(s.greenAction);
    }
    private void save(){
        // Revalidate the same instance; it may have been removed while the screen was open.
        if(QueueWidget.kindForId(this,widgetId)!=kind){finish();return;}
        if(!WidgetAppearance.save(this,widgetId,draft())){
            Toast.makeText(this,"Не удалось сохранить настройки",Toast.LENGTH_LONG).show();return;
        }
        QueueWidget.configurationChanged(this,widgetId);
        setResult(RESULT_OK,result());finish();
    }
    @Override protected void onSaveInstanceState(Bundle out){
        super.onSaveInstanceState(out);
        if(theme!=null)out.putString("draft",draft().key());
    }
}



