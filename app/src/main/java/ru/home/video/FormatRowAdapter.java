package ru.home.video;

import android.content.Context;
import android.text.Layout;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.TextView;
import java.util.List;

/** Both spinner selection and dialog list use wrapping text, not an ellipsized single line. */
final class FormatRowAdapter extends ArrayAdapter<String> {
 FormatRowAdapter(Context c,List<String> items){super(c,android.R.layout.simple_spinner_item,items);}
 private View row(int position,View convert,boolean dropdown){
  TextView v=convert instanceof TextView?(TextView)convert:new TextView(getContext());
  float density=getContext().getResources().getDisplayMetrics().density;
  v.setSingleLine(false);v.setMaxLines(Integer.MAX_VALUE);v.setEllipsize(null);
  v.setHorizontallyScrolling(false);v.setBreakStrategy(Layout.BREAK_STRATEGY_HIGH_QUALITY);
  v.setTextSize(15);v.setTextColor(0xffeeeeee);
  int pad=(int)(12*density+.5f);v.setPadding(pad,pad,pad,pad);
  v.setMinHeight((int)(48*density+.5f));
  v.setGravity(android.view.Gravity.CENTER_VERTICAL);
  v.setText(FormatLabel.display(getItem(position)));
  return v;
 }
 @Override public View getView(int position,View convert,ViewGroup parent){return row(position,convert,false);}
 @Override public View getDropDownView(int position,View convert,ViewGroup parent){return row(position,convert,true);}
}
