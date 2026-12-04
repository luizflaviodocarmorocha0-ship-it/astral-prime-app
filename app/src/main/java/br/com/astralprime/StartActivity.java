package br.com.astralprime;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONObject;

public final class StartActivity extends Activity {
    private TextView resume;
    private PlaybackMemory.Progress latest;
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Api.init(this);
        LinearLayout root=TvScreen.column(this);
        LinearLayout columns=new LinearLayout(this);
        root.addView(columns,new LinearLayout.LayoutParams(-1,-1));
        LinearLayout menu=new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        columns.addView(menu,new LinearLayout.LayoutParams(TvQr.dp(this,152),-1));
        ImageView logo=new ImageView(this);
        logo.setImageResource(R.drawable.ic_brand);
        logo.setContentDescription("Astral Prime");
        logo.setScaleType(ImageView.ScaleType.FIT_START);
        menu.addView(logo, -1, TvQr.dp(this,68));
        TextView live=TvScreen.action(this,menu,"Canais",()->catalog("live"));
        TvScreen.action(this,menu,"Filmes",()->catalog("movie"));
        TvScreen.action(this,menu,"Séries",()->catalog("series"));
        TvScreen.action(this,menu,"Minha conta",()->startActivity(new Intent(this,AccountActivity.class)));
        TvScreen.action(this,menu,"Sair",()->{
            new android.app.AlertDialog.Builder(this).setTitle("Sair da TV?")
                    .setNegativeButton("Cancelar",null).setPositiveButton("Sair",(dialog,which)->{
                        Api.logout();
                        startActivity(new Intent(this,LoginActivity.class));
                        finish();
                    }).show();
        });
        LinearLayout hero=new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setBackgroundResource(R.drawable.card_bg);
        int inset=TvQr.dp(this,28);
        hero.setPadding(inset,inset,inset,inset);
        columns.addView(hero,new LinearLayout.LayoutParams(0,-1,1));
        TvScreen.title(this,hero,"ASTRAL PRIME",19);
        TextView greeting=TvScreen.title(this,hero,"O que vamos assistir?",36);
        resume=TvScreen.action(this,hero,"Continue assistindo",()->{
            if(latest==null)return;
            PlayQueue.set(java.util.Collections.singletonList(latest.entry),0);
            startActivity(new Intent(this,VideoActivity.class));
        });
        TvScreen.action(this,hero,"Ver canais ao vivo",()->catalog("live"));
        TvScreen.action(this,hero,"Explorar filmes",()->catalog("movie"));
        setContentView(root);
        live.requestFocus();
        new Thread(()->{
            try{
                JSONObject profile=Api.profile(false);
                if(!"teste".equals(profile.optString("tipo"))){
                    String name=profile.optString("nome","").trim();
                    if(!name.isEmpty()&&!name.equals(Api.user()))runOnUiThread(()->{
                        if(!isFinishing())greeting.setText("Olá, "+name.split("\\s+",2)[0]);
                    });
                }
                if("expirado".equals(profile.optString("status")))runOnUiThread(()->{
                    if(!isFinishing())startActivity(new Intent(this,AccountActivity.class));
                });
            }catch(Api.ApiException ignored){}
        }).start();
    }
    private void catalog(String type){startActivity(new Intent(this,HomeActivity.class).putExtra("section",type));}
    @Override protected void onResume(){
        super.onResume();
        latest=PlaybackMemory.latest(this);
        if(resume!=null){
            resume.setVisibility(latest==null?android.view.View.GONE:android.view.View.VISIBLE);
            if(latest!=null)resume.setText("Continuar · "+latest.entry.title);
        }
    }
}
