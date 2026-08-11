package com.mtg.voucher;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.print.PrintAttributes;
import android.print.PrintManager;
import android.view.Gravity;
import android.view.View;
import android.webkit.WebView;
import android.widget.*;

import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private EditText ip,port,user,pass,count,prefix;
    private Spinner profiles;
    private TextView status;
    private LinearLayout settingsPanel,voucherContainer;
    private SharedPreferences prefs;
    private final ExecutorService executor=Executors.newSingleThreadExecutor();
    private final SecureRandom random=new SecureRandom();
    private final ArrayList<Voucher> vouchers=new ArrayList<>();

    static class Voucher {
        String username,password,profile,validity;
        Voucher(String u,String p,String pr,String val){username=u;password=p;profile=pr;validity=val;}
    }

    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        setContentView(R.layout.activity_main);

        ip=findViewById(R.id.routerIp); port=findViewById(R.id.routerPort);
        user=findViewById(R.id.routerUser); pass=findViewById(R.id.routerPass);
        count=findViewById(R.id.countInput); prefix=findViewById(R.id.prefixInput);
        profiles=findViewById(R.id.profileSpinner); status=findViewById(R.id.status);
        settingsPanel=findViewById(R.id.settingsPanel); voucherContainer=findViewById(R.id.voucherContainer);

        prefs=getSharedPreferences("mtg",MODE_PRIVATE);
        ip.setText(prefs.getString("ip","192.168.88.1"));
        port.setText(prefs.getString("port","8728"));
        user.setText(prefs.getString("user",""));
        pass.setText(prefs.getString("pass",""));

        findViewById(R.id.settingsBtn).setOnClickListener(v ->
                settingsPanel.setVisibility(settingsPanel.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE));
        findViewById(R.id.testBtn).setOnClickListener(v -> testAndLoad());
        findViewById(R.id.generateBtn).setOnClickListener(v -> generate());
        findViewById(R.id.printBtn).setOnClickListener(v -> printAll());
    }

    private RouterOsApi connect() throws Exception {
        return new RouterOsApi(
                ip.getText().toString().trim(),
                Integer.parseInt(port.getText().toString().trim()),
                user.getText().toString(),
                pass.getText().toString()
        );
    }

    private void testAndLoad(){
        status.setText("Connecting...");
        executor.execute(() -> {
            try(RouterOsApi api=connect()){
                api.command("/system/resource/print");
                List<Map<String,String>> rows=api.command(
                        "/user-manager/profile/print",
                        "=.proplist=name,validity,starts-when"
                );
                ArrayList<String> names=new ArrayList<>();
                HashMap<String,String> validityMap=new HashMap<>();
                for(Map<String,String> r:rows){
                    String n=r.get("name");
                    if(n!=null&&!n.isEmpty()){
                        names.add(n);
                        validityMap.put(n,r.getOrDefault("validity",""));
                    }
                }
                prefs.edit().putString("ip",ip.getText().toString().trim())
                        .putString("port",port.getText().toString().trim())
                        .putString("user",user.getText().toString())
                        .putString("pass",pass.getText().toString()).apply();

                runOnUiThread(() -> {
                    profiles.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,names));
                    profiles.setTag(validityMap);
                    status.setText("Connected ✓ — "+names.size()+" profiles");
                    settingsPanel.setVisibility(View.GONE);
                });
            }catch(Exception e){
                runOnUiThread(() -> status.setText("Connection failed: "+friendly(e)));
            }
        });
    }

    private void generate(){
        if(profiles.getSelectedItem()==null){toast("Test connection first");return;}
        int n;
        try{n=Integer.parseInt(count.getText().toString().trim());}catch(Exception e){toast("Invalid count");return;}
        if(n<1||n>100){toast("Choose 1 to 100");return;}
        String prof=profiles.getSelectedItem().toString();
        String pre=prefix.getText().toString().trim();
        @SuppressWarnings("unchecked")
        HashMap<String,String> vm=(HashMap<String,String>)profiles.getTag();
        String validity=vm==null?"":vm.getOrDefault(prof,"");

        vouchers.clear(); voucherContainer.removeAllViews(); status.setText("Generating...");
        int total=n;
        executor.execute(() -> {
            try(RouterOsApi api=connect()){
                for(int i=0;i<total;i++){
                    String un=pre+randomText(6,"abcdefghjkmnpqrstuvwxyz23456789");
                    String pw=randomText(8,"ABCDEFGHJKLMNPQRSTUVWXYZabcdefghjkmnpqrstuvwxyz23456789");

                    api.command(
                            "/user-manager/user/add",
                            "=name="+un,
                            "=password="+pw,
                            "=shared-users=1"
                    );

                    try{
                        api.command(
                                "/user-manager/user-profile/add",
                                "=user="+un,
                                "=profile="+prof
                        );
                    }catch(Exception assignErr){
                        try{
                            api.command(
                                    "/user-manager/user/remove",
                                    "=.id="+findUserId(api,un)
                            );
                        }catch(Exception ignored){}
                        throw assignErr;
                    }

                    Voucher v=new Voucher(un,pw,prof,validity);
                    vouchers.add(v);
                    int done=vouchers.size();
                    runOnUiThread(() -> { addCard(v); status.setText("Generated "+done+" / "+total); });
                }
                runOnUiThread(() -> status.setText("Generated "+vouchers.size()+" vouchers ✓"));
            }catch(Exception e){
                runOnUiThread(() -> status.setText("Stopped: "+friendly(e)));
            }
        });
    }

    private String findUserId(RouterOsApi api,String name)throws Exception{
        List<Map<String,String>> rows=api.command(
                "/user-manager/user/print",
                "=.proplist=.id,name",
                "?name="+name
        );
        if(rows.isEmpty())throw new Exception("User not found for rollback");
        return rows.get(0).get(".id");
    }

    private String randomText(int len,String chars){
        StringBuilder s=new StringBuilder();
        for(int i=0;i<len;i++)s.append(chars.charAt(random.nextInt(chars.length())));
        return s.toString();
    }

    private void addCard(Voucher v){
        LinearLayout box=new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(24,20,24,20); box.setBackgroundResource(R.drawable.panel);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2); lp.setMargins(0,0,0,14); box.setLayoutParams(lp);
        box.addView(t("MTG",26,true)); box.addView(t("WiFi ACCESS VOUCHER",13,true));
        box.addView(t("USERNAME",10,false)); box.addView(t(v.username,22,true));
        box.addView(t("PASSWORD",10,false)); box.addView(t(v.password,22,true));
        box.addView(t("PROFILE: "+v.profile+(v.validity.isEmpty()?"":" • "+v.validity),12,false));
        Button share=new Button(this); share.setText("SHARE");
        share.setOnClickListener(x -> share(v)); box.addView(share);
        voucherContainer.addView(box);
    }

    private TextView t(String s,int sz,boolean bold){
        TextView t=new TextView(this);t.setText(s);t.setTextSize(sz);t.setGravity(Gravity.CENTER_HORIZONTAL);
        t.setPadding(4,4,4,4);if(bold)t.setTypeface(null,android.graphics.Typeface.BOLD);return t;
    }

    private void share(Voucher v){
        String txt="MTG WiFi ACCESS VOUCHER\nUsername: "+v.username+"\nPassword: "+v.password+
                "\nProfile: "+v.profile+(v.validity.isEmpty()?"":"\nValidity: "+v.validity);
        Intent i=new Intent(Intent.ACTION_SEND);i.setType("text/plain");i.putExtra(Intent.EXTRA_TEXT,txt);
        startActivity(Intent.createChooser(i,"Share voucher"));
    }

    private void printAll(){
        if(vouchers.isEmpty()){toast("Generate vouchers first");return;}
        StringBuilder h=new StringBuilder("<html><head><style>@page{size:A4;margin:8mm}body{font-family:Arial}.g{display:grid;grid-template-columns:repeat(3,1fr);gap:7px}.v{border:1px solid #222;padding:10px;text-align:center;break-inside:avoid}.b{font-size:20px;font-weight:bold}.l{font-size:10px;color:#555}</style></head><body><div class='g'>");
        for(Voucher v:vouchers)h.append("<div class='v'><b>MTG</b><br>WiFi ACCESS VOUCHER<div class='l'>USERNAME</div><div class='b'>")
                .append(v.username).append("</div><div class='l'>PASSWORD</div><div class='b'>").append(v.password)
                .append("</div><div>").append(v.profile).append(v.validity.isEmpty()?"":" • "+v.validity).append("</div></div>");
        h.append("</div></body></html>");
        WebView w=new WebView(this);w.loadDataWithBaseURL(null,h.toString(),"text/html","UTF-8",null);
        w.postDelayed(() -> {
            PrintManager pm=(PrintManager)getSystemService(PRINT_SERVICE);
            pm.print("MTG Vouchers",w.createPrintDocumentAdapter("MTG Vouchers"),new PrintAttributes.Builder().build());
        },700);
    }

    private String friendly(Exception e){
        String m=e.getMessage()==null?e.getClass().getSimpleName():e.getMessage();
        String l=m.toLowerCase();
        if(l.contains("refused"))return "API service is disabled. Enable IP > Services > api (8728)";
        if(l.contains("timed out"))return "Router/API not reachable";
        if(l.contains("invalid user")||l.contains("not permitted")||l.contains("cannot log in"))return "Wrong username/password or insufficient policy";
        return m;
    }

    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
}
