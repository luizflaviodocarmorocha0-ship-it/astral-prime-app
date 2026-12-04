package br.com.astralprime;

import android.app.Activity;
import android.app.AlertDialog;
import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

final class ChannelGuide {
    private ChannelGuide() {}

    static void show(Activity activity,String id,String name) {
        AlertDialog dialog=new AlertDialog.Builder(activity).setTitle(name)
                .setMessage("Carregando programação…").setPositiveButton("Voltar",null).create();
        dialog.show();
        new Thread(()->{
            String message;
            try{
                JSONArray rows=Api.info("live",id).optJSONArray("epg_listings");
                List<String> slots=new ArrayList<>();
                if(rows!=null)for(int i=0;i<Math.min(8,rows.length());i++){
                    JSONObject row=rows.optJSONObject(i);
                    if(row==null)continue;
                    String title=title(row.optString("title",""));
                    if(!title.isEmpty())slots.add(clock(row.optString("start"))+"  "+title);
                }
                message=slots.isEmpty()?"Programação indisponível neste canal.":android.text.TextUtils.join("\n\n",slots);
            }catch(Api.ApiException error){message=error.getMessage();}
            final String result=message;
            activity.runOnUiThread(()->{if(!activity.isFinishing()&&dialog.isShowing())dialog.setMessage(result);});
        }).start();
    }
    private static String clock(String value){
        if(value.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}[ T][0-9]{2}:[0-9]{2}.*"))return value.substring(11,16);
        return value.matches("[0-9]{2}:[0-9]{2}")?value:"";
    }
    private static String title(String value){
        if(value.length()%4!=0||!value.matches("[A-Za-z0-9+/]+={0,2}"))return value;
        try{
            String text=StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(Base64.decode(value,Base64.DEFAULT))).toString();
            return text.matches(".*\\p{L}.*")&&!text.matches(".*\\p{Cntrl}.*")?text:value;
        }catch(Exception ignored){return value;}
    }
}
