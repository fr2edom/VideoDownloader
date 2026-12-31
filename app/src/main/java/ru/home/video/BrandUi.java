package ru.home.video;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.TextView;

/** Shared VidLode presentation for the statistics and widget configuration screens. */
final class BrandUi {
    static final int BACKGROUND=0xff191919, HEADER=0xff272727, PANEL=0xff242424,
        BUTTON=0xff303030, DIVIDER=0xff373737, ACCENT=0xff80b82d,
        PRIMARY=0xff93c94a, TEXT=0xffeeeeee, MUTED=0xffbdbdbd;
    private BrandUi(){}
    static int dp(Context c,float n){return Math.round(n*c.getResources().getDisplayMetrics().density);}
    static GradientDrawable rounded(Context c,int color,int radius){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(c,radius));return d;
    }
    static GradientDrawable outline(Context c,int color,int stroke){
        GradientDrawable d=rounded(c,color,12);d.setStroke(dp(c,1),stroke);return d;
    }
    private static RippleDrawable ripple(Context c,Drawable content){
        return new RippleDrawable(ColorStateList.valueOf(0x3370a821),content,rounded(c,0xffffffff,12));
    }
    static TextView text(Context c,String value,int size,int color,boolean bold){
        TextView t=new TextView(c);t.setText(value);t.setTextSize(size);t.setTextColor(color);
        if(bold)t.setTypeface(null,Typeface.BOLD);return t;
    }
    static LinearLayout column(Context c){
        LinearLayout l=new LinearLayout(c);l.setOrientation(LinearLayout.VERTICAL);return l;
    }
    static LinearLayout header(Context c,String title){
        LinearLayout row=new LinearLayout(c);row.setGravity(Gravity.CENTER_VERTICAL);row.setBackgroundColor(HEADER);
        row.setPadding(dp(c,16),dp(c,12),dp(c,16),dp(c,12));
        ImageView mark=new ImageView(c);mark.setImageResource(R.drawable.ic_vidlode_notification);
        mark.setColorFilter(ACCENT);mark.setContentDescription(null);
        LinearLayout.LayoutParams icon=new LinearLayout.LayoutParams(dp(c,26),dp(c,26));icon.rightMargin=dp(c,12);row.addView(mark,icon);
        row.addView(text(c,title,21,TEXT,true),new LinearLayout.LayoutParams(0,-2,1));
        return row;
    }
    static LinearLayout card(Context c,LinearLayout parent){
        LinearLayout card=column(c);card.setBackground(rounded(c,PANEL,14));
        card.setPadding(dp(c,12),dp(c,11),dp(c,12),dp(c,12));
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.bottomMargin=dp(c,12);parent.addView(card,p);
        return card;
    }
    static TextView heading(Context c,LinearLayout parent,String label){
        TextView title=text(c,label,16,PRIMARY,true);
        title.setPadding(0,0,0,dp(c,8));parent.addView(title);return title;
    }
    static void divider(Context c,LinearLayout parent){
        View line=new View(c);line.setBackgroundColor(DIVIDER);
        parent.addView(line,new LinearLayout.LayoutParams(-1,dp(c,1)));
    }
    static Button button(Context c,String label,int icon,boolean primary){
        Button b=new Button(c);b.setText(label);b.setAllCaps(false);b.setTextSize(13);
        b.setGravity(Gravity.CENTER);b.setMinWidth(0);b.setMinimumWidth(0);
        b.setMinHeight(dp(c,52));b.setMinimumHeight(dp(c,52));
        b.setPadding(dp(c,7),dp(c,7),dp(c,7),dp(c,7));
        b.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},
            new int[]{0xff777777,primary?0xff151515:TEXT}));
        b.setTypeface(null,Typeface.BOLD);b.setBackground(ripple(c,rounded(c,primary?PRIMARY:BUTTON,12)));
        if(icon!=0){
            Drawable d=c.getDrawable(icon);
            if(d!=null){d=d.mutate();d.setBounds(0,0,dp(c,21),dp(c,21));
                b.setCompoundDrawables(null,d,null,null);b.setCompoundDrawableTintList(b.getTextColors());b.setCompoundDrawablePadding(dp(c,2));}
        }
        return b;
    }
    static LinearLayout actions(Context c,Button... buttons){
        LinearLayout row=new LinearLayout(c);row.setBaselineAligned(false);
        for(int i=0;i<buttons.length;i++){
            // Allow multiline labels to increase the toolbar height without filling the window.
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,-2,1);
            if(i>0)p.leftMargin=dp(c,6);
            row.addView(buttons[i],p);
        }
        return row;
    }
    static RadioButton choice(Context c,String label){
        RadioButton button=new RadioButton(c);button.setId(View.generateViewId());
        button.setText(label);button.setTextSize(14);button.setGravity(Gravity.CENTER);
        button.setButtonDrawable((Drawable)null);button.setMinWidth(0);button.setMinimumWidth(0);button.setMinHeight(dp(c,48));
        button.setPadding(dp(c,6),dp(c,8),dp(c,6),dp(c,8));
        StateListDrawable states=new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_checked},outline(c,0xff303d24,ACCENT));
        states.addState(new int[]{},rounded(c,BUTTON,12));
        button.setBackground(ripple(c,states));
        button.setTextColor(new ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},
            new int[]{PRIMARY,TEXT}));return button;
    }
    static void insets(View root){
        root.setOnApplyWindowInsetsListener((view,insets)->{
            if(Build.VERSION.SDK_INT>=30){
                android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
                view.setPadding(bars.left,bars.top,bars.right,bars.bottom);
            }else view.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),
                insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());
            return insets;
        });
    }
}
