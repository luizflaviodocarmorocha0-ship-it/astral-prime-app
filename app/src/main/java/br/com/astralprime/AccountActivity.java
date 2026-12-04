package br.com.astralprime;

import android.app.Activity;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;
import org.json.JSONObject;
import java.text.SimpleDateFormat;
import java.util.Locale;

public final class AccountActivity extends Activity {
    private static final String[] IDS = {"quinzenal", "mensal", "trimestral", "semestral", "anual"};
    private static final String[] LABELS = {"Quinzenal · R$ 12,90", "Mensal · R$ 24,90", "Trimestral · R$ 69,90", "Semestral · R$ 129,90", "Anual · R$ 249,90"};
    private TextView details;
    private boolean fetching;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Api.init(this);
        LinearLayout root = TvScreen.column(this);
        TvScreen.title(this, root, "Minha conta", 30);
        LinearLayout columns = new LinearLayout(this);
        root.addView(columns, new LinearLayout.LayoutParams(-1,-1));
        LinearLayout access = new LinearLayout(this);
        access.setOrientation(LinearLayout.VERTICAL);
        access.setPadding(0, 0, TvQr.dp(this,20), 0);
        columns.addView(access,new LinearLayout.LayoutParams(0,-1,1));
        details = TvScreen.title(this, access, "Consultando acesso…", 19);
        TvScreen.action(this, access, "Atualizar acesso", () -> load(true));
        TvScreen.action(this, access, "Voltar", this::finish);
        LinearLayout plans = new LinearLayout(this);
        plans.setOrientation(LinearLayout.VERTICAL);
        columns.addView(plans,new LinearLayout.LayoutParams(0,-1,1));
        TvScreen.title(this, plans, "Renovar no celular", 19);
        for (int i=0;i<IDS.length;i++) {
            final int index=i;
            TvScreen.action(this, plans, LABELS[i], () -> TvQr.show(this, LABELS[index],
                    "https://assine.astralprime.com.br/?plano="+IDS[index],
                    "Escaneie com o celular e confirme seu acesso. Após pagar, toque em Atualizar acesso na TV."));
        }
        setContentView(root);
        load(false);
    }

    private void load(boolean refresh) {
        if(fetching)return;
        fetching=true;
        new Thread(() -> {
            String label;
            try {
                JSONObject profile=Api.profile(refresh);
                String plan=profile.optString("plano","");
                String status="expirado".equals(profile.optString("status"))?"Acesso vencido":
                        "teste".equals(profile.optString("tipo"))?"Teste ativo":"Assinatura ativa";
                label= status+(plan.isEmpty()?"":" · "+plan);
                String validity=profile.optString("validade_em","");
                if(validity.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}T.*")) {
                    SimpleDateFormat parser=new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss",Locale.ROOT);
                    parser.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
                    try { label += "\nVálido até "+new SimpleDateFormat("dd/MM/yyyy 'às' HH:mm",new Locale("pt","BR")).format(parser.parse(validity.substring(0,19))); }
                    catch (java.text.ParseException ignored) {}
                }
                String username=profile.optString("usuario","");
                if(!username.isEmpty())label+="\nUsuário "+username;
            } catch (Api.ApiException error) {label=error.getMessage();}
            final String result=label;
            runOnUiThread(() -> {fetching=false;if(!isFinishing()&&!isDestroyed())details.setText(result);});
        }).start();
    }
}
