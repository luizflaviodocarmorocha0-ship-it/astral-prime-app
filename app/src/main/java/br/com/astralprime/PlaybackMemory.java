package br.com.astralprime;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONObject;
import java.util.HashSet;
import java.util.Set;

final class PlaybackMemory {
    private PlaybackMemory() {}
    private static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences("tv_library_" + (Api.user()==null?"":Api.user()), Context.MODE_PRIVATE);
    }
    static final class Progress {
        final PlayQueue.Entry entry;
        final long position;
        Progress(PlayQueue.Entry entry,long position){this.entry=entry;this.position=position;}
    }
    static Progress latest(Context ctx) {
        try {
            JSONObject data=new JSONObject(prefs(ctx).getString("latest","{}"));
            return new Progress(new PlayQueue.Entry(data.getString("type"),data.getString("id"),data.getString("ext"),
                    data.getString("title"),data.optString("subtitle")),data.getLong("position"));
        } catch(org.json.JSONException ignored) {return null;}
    }
    static long position(Context ctx,PlayQueue.Entry entry){
        Progress progress=latest(ctx);
        return progress!=null&&progress.entry.type.equals(entry.type)&&progress.entry.id.equals(entry.id)?progress.position:0;
    }
    static void save(Context ctx,PlayQueue.Entry entry,long position,long duration){
        if("live".equals(entry.type)||position<10000)return;
        if(duration>0&&position>=duration-15000){forget(ctx,entry);return;}
        try{
            JSONObject data=new JSONObject().put("type",entry.type).put("id",entry.id).put("ext",entry.ext==null?"mp4":entry.ext)
                    .put("title",entry.title).put("subtitle",entry.subtitle==null?"":entry.subtitle).put("position",position);
            prefs(ctx).edit().putString("latest",data.toString()).apply();
        }catch(org.json.JSONException ignored){}
    }
    static void forget(Context ctx,PlayQueue.Entry entry){
        if(position(ctx,entry)>0)prefs(ctx).edit().remove("latest").apply();
    }
    static boolean isFavorite(Context ctx,String type,String id){
        return prefs(ctx).getStringSet("favorites",java.util.Collections.emptySet()).contains(type+":"+id);
    }
    static boolean toggle(Context ctx,String type,String id){
        Set<String> favorites=new HashSet<>(prefs(ctx).getStringSet("favorites",java.util.Collections.emptySet()));
        String key=type+":"+id;
        boolean added=favorites.add(key);
        if(!added)favorites.remove(key);
        prefs(ctx).edit().putStringSet("favorites",favorites).apply();
        return added;
    }
}
