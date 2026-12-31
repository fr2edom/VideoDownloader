package ru.home.video;

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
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
    private CheckBox volume,eta,graph,counts,colors,green;

    @Override public void onCreate(Bundle saved){
        super.onCreate(saved);
        widgetId=getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,AppWidgetManager.INVALID_APPWIDGET_ID);
        setResult(RESULT_CANCELED,result());
        kind=QueueWidget.kindForId(this,widgetId);
        if(kind==null){finish();return;}
        initial=WidgetAppearance.read(this,widgetId);
        WidgetStyle draft=saved==null?initial:WidgetStyle.decode(saved.getString("draft"),initial);
        setTitle("Настройки виджета");
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        // Keep the save/cancel buttons reachable in landscape and at large font scales.
        ScrollView scroll=new ScrollView(this);
        LinearLayout body=new LinearLayout(this);body.setOrientation(LinearLayout.VERTICAL);
        int inset=dp(16);body.setPadding(inset,inset,inset,inset);scroll.addView(body);
        root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        TextView title=new TextView(this);title.setText(kind.title());title.setTextSize(21);body.addView(title);
        theme=choices(body,"Тема",new String[]{"Тёмная","Светлая","AMOLED"},draft.theme);
        opacity=choices(body,"Непрозрачность фона",new String[]{"100%","85%","65%"},draft.opacity);
        if(kind.progress){
            volume=check(body,"Объём загрузки",draft.volume);
            eta=check(body,"Оставшееся время",draft.eta);
        }
        if(kind.counts)counts=check(body,"Количество заданий",draft.counts);
        if(kind==QueueWidget.Kind.SPEED)graph=check(body,"График суммарной скорости",draft.graph);
        if(kind!=QueueWidget.Kind.CONTROLS)colors=check(body,"Цветовая индикация состояния",draft.stateColors);
        if(kind.action){
            green=check(body,"Фирменная зелёная кнопка",draft.greenAction);
            TextView note=new TextView(this);note.setText("Если отключено, цвет кнопки соответствует выбранной теме.");body.addView(note);
        }
        Button reset=new Button(this);reset.setText("По умолчанию");body.addView(reset);
        reset.setOnClickListener(v->applyToForm(WidgetStyle.defaults()));
        LinearLayout actions=new LinearLayout(this);actions.setPadding(dp(8),0,dp(8),dp(8));
        Button cancel=new Button(this);cancel.setText("Отмена");Button save=new Button(this);save.setText("Сохранить");
        actions.addView(cancel,new LinearLayout.LayoutParams(0,-2,1));
        actions.addView(save,new LinearLayout.LayoutParams(0,-2,1));
        root.addView(actions);
        root.setOnApplyWindowInsetsListener((view,insets)->{
            if(android.os.Build.VERSION.SDK_INT>=30){
                android.graphics.Insets bars=insets.getInsets(android.view.WindowInsets.Type.systemBars()|android.view.WindowInsets.Type.displayCutout());
                view.setPadding(bars.left,bars.top,bars.right,bars.bottom);
            }else view.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),
                insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());
            return insets;
        });
        cancel.setOnClickListener(v->finish());
        save.setOnClickListener(v->save());
        setContentView(root);
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private Intent result(){return new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,widgetId);}
    private RadioGroup choices(LinearLayout body,String heading,String[] labels,int current){
        TextView label=new TextView(this);label.setText(heading);label.setTextSize(15);
        label.setPadding(0,dp(12),0,0);body.addView(label);
        RadioGroup group=new RadioGroup(this);group.setOrientation(RadioGroup.VERTICAL);
        for(String text:labels){
            RadioButton button=new RadioButton(this);button.setId(View.generateViewId());
            button.setText(text);group.addView(button);
        }
        group.check(group.getChildAt(current).getId());body.addView(group);return group;
    }
    private CheckBox check(LinearLayout body,String label,boolean checked){
        CheckBox b=new CheckBox(this);b.setText(label);b.setChecked(checked);body.addView(b);return b;
    }
    private static int selection(RadioGroup g){return g.indexOfChild(g.findViewById(g.getCheckedRadioButtonId()));}
    private static boolean checked(CheckBox b,boolean fallback){return b==null?fallback:b.isChecked();}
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
