package com.yuro.nativeapp

import android.app.*
import android.os.*
import android.content.*
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.*
import android.view.inputmethod.InputMethodManager
import android.webkit.*
import android.widget.*
import android.text.InputType
import android.util.LruCache
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.PlaybackException
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import org.json.*
import org.jsoup.Jsoup
import java.net.*
import java.util.concurrent.Executors
import kotlin.math.max

object NativeImage {
    private val ready = runCatching { System.loadLibrary("yuro_image") }.isSuccess
    external fun contrast(pixels: IntArray): Int
    fun light(bitmap: Bitmap): Boolean {
        val scaled = Bitmap.createScaledBitmap(bitmap, 12, 12, true)
        val pixels = IntArray(144)
        scaled.getPixels(pixels,0,12,0,0,12,12)
        if (scaled !== bitmap) scaled.recycle()
        return if (ready) runCatching { contrast(pixels) == 1 }.getOrDefault(false)
        else pixels.sumOf { ((it shr 16 and 255)*0.2126 + (it shr 8 and 255)*0.7152 + (it and 255)*0.0722) } / 144 > 145
    }
}

data class Media(val id:Int,val type:String,val title:String,val roman:String,val cover:String,val banner:String,val description:String,val score:Int,val units:Int,val format:String,val status:String,val links:List<Pair<String,String>>,val raw:JSONObject)
data class Chapter(val id:String,val title:String,val number:Double)
data class PageResult(val list:List<Media>,val more:Boolean)

class MainActivity : Activity() {
    private val worker=Executors.newFixedThreadPool(3)
    private val images=Executors.newFixedThreadPool(3)
    private val cache=object:LruCache<String,Bitmap>(24*1024*1024){
        override fun sizeOf(key:String,value:Bitmap)=value.byteCount
    }
    private val apiCache=HashMap<String,Pair<Long,JSONObject>>()
    private val prefs by lazy { getSharedPreferences("yuro_native",MODE_PRIVATE) }
    private lateinit var root:FrameLayout
    private lateinit var shell:LinearLayout
    private lateinit var body:LinearLayout
    private lateinit var pill:LinearLayout
    private var tab=0
    private var epoch=0
    private var returnAction:(()->Unit)?=null
    private var web:WebView?=null
    private var player:ExoPlayer?=null
    private var custom:View?=null
    private var customCallback:WebChromeClient.CustomViewCallback?=null
    private var oldOrientation=android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    private var searchText=""
    private var sort="TRENDING_DESC"
    private var genre=""
    private var readerFit=true
    private var light=false
    private var lastPage=1
    private val labels=listOf("Home","Anime","Manga","Library","Settings")
    private val fields="id type title { english romaji native } coverImage { extraLarge large } bannerImage description(asHtml:false) averageScore episodes chapters nextAiringEpisode { episode } format status externalLinks { site url }"
    private val bg get()=if(light) Color.rgb(246,246,246) else Color.rgb(13,13,14)
    private val surface get()=if(light) Color.WHITE else Color.rgb(26,26,28)
    private val fg get()=if(light) Color.rgb(15,15,15) else Color.WHITE
    private val muted get()=if(light) Color.rgb(90,90,90) else Color.rgb(165,165,170)
    private fun dp(v:Int)=(v*resources.displayMetrics.density+0.5f).toInt()
    private fun round(color:Int,r:Int,stroke:Int?=null)=GradientDrawable().apply{setColor(color);cornerRadius=dp(r).toFloat();if(stroke!=null)setStroke(dp(1),stroke)}
    private fun col()=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
    private fun row()=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
    private fun label(s:String,size:Int=14,c:Int=fg,bold:Boolean=false)=TextView(this).apply{text=s;textSize=size.toFloat();setTextColor(c);if(bold)setTypeface(null,Typeface.BOLD);includeFontPadding=false}
    private fun action(s:String,click:()->Unit)=label(s,14,fg,true).apply{
        gravity=Gravity.CENTER;minHeight=dp(46);setPadding(dp(15),dp(10),dp(15),dp(10))
        background=round(surface,18,if(light)0xffdedede.toInt() else 0xff393939.toInt())
        isClickable=true;isFocusable=true;setOnClickListener{click()}
    }
    private fun gap(parent:LinearLayout,n:Int=12){parent.addView(View(this),LinearLayout.LayoutParams(1,dp(n)))}
    private fun horizontal(parent:LinearLayout,vararg buttons:View){
        val line=row();buttons.forEachIndexed{i,v->line.addView(v,LinearLayout.LayoutParams(0,-2,1f).apply{if(i>0)marginStart=dp(8)})};parent.addView(line)
    }
    private fun heading(s:String){gap(body,20);body.addView(label(s,22,fg,true));gap(body,12)}
    override fun onCreate(state:Bundle?){
        super.onCreate(state)
        light=prefs.getBoolean("light",false)
        readerFit=prefs.getBoolean("readerFit",true)
        if(Build.VERSION.SDK_INT>=30)window.setDecorFitsSystemWindows(false)
        showTab(0)
    }
    private fun reset(title:String,nav:Boolean=true,scroll:Boolean=true,back:(()->Unit)?=null):Int{
        endFullscreen()
        web?.let{it.stopLoading();it.loadUrl("about:blank");it.destroy()};web=null
        player?.release();player=null
        epoch++;returnAction=back
        root=FrameLayout(this).apply{setBackgroundColor(bg)}
        shell=col()
        root.addView(shell,FrameLayout.LayoutParams(-1,-1))
        setContentView(root)
        if(Build.VERSION.SDK_INT>=30){
        root.setOnApplyWindowInsetsListener{v,i->
            val bars=i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val ime=i.getInsets(WindowInsets.Type.ime())
            v.setPadding(bars.left,bars.top,bars.right,max(bars.bottom,ime.bottom))
            i
        }
        root.requestApplyInsets()
        window.insetsController?.setSystemBarsAppearance(
            if(light) WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS else 0,
            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS)
        }
        val bar=row().apply{setPadding(dp(18),dp(12),dp(18),dp(12))}
        if(back!=null){bar.addView(action("‹"){back()},LinearLayout.LayoutParams(dp(46),dp(44)));bar.addView(View(this),LinearLayout.LayoutParams(dp(12),1))}
        bar.addView(label(title,22,fg,true),LinearLayout.LayoutParams(0,-2,1f))
        if(nav)bar.addView(action("Search"){searchDialog()})
        shell.addView(bar)
        body=col().apply{setPadding(dp(16),dp(4),dp(16),dp(if(nav)100 else 18))}
        if(scroll){
            val sc=ScrollView(this).apply{isFillViewport=true;clipToPadding=false;addView(body,ScrollView.LayoutParams(-1,-2))}
            shell.addView(sc,LinearLayout.LayoutParams(-1,0,1f))
        }else shell.addView(body,LinearLayout.LayoutParams(-1,0,1f))
        if(nav)makePill()
        return epoch
    }
    private fun makePill(){
        pill=row().apply{gravity=Gravity.CENTER;setPadding(dp(7),dp(6),dp(7),dp(6));background=round(Color.BLACK,40,0xff414141.toInt());elevation=dp(12)}
        labels.forEachIndexed{i,name->
            val b=col().apply{gravity=Gravity.CENTER;isClickable=true;isFocusable=true;contentDescription=name
                background=round(if(i==tab)0xff303032.toInt() else Color.BLACK,30)
                addView(NavGlyph(this@MainActivity,i,if(i==tab)Color.WHITE else 0xffa2a2a6.toInt()),LinearLayout.LayoutParams(dp(24),dp(24)))
                addView(label(name,10,if(i==tab)Color.WHITE else 0xffa2a2a6.toInt(),i==tab).apply{gravity=Gravity.CENTER})
                setOnClickListener{searchText="";genre="";sort="TRENDING_DESC";showTab(i)}
            }
            pill.addView(b,LinearLayout.LayoutParams(0,dp(56),1f))
        }
        root.addView(pill,FrameLayout.LayoutParams(-1,dp(68),Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply{setMargins(dp(16),0,dp(16),dp(10))})
    }
    private fun showTab(n:Int){
        tab=n;searchText="";lastPage=1
        when(n){0->home();1,2->browse();3->library();4->settings()}
    }
    private fun waitText()=label("Loading…",14,muted).also{body.addView(it)}
    private fun <T> task(token:Int,status:TextView,work:()->T,done:(T)->Unit,retry:()->Unit){
        worker.execute{
            val result=runCatching(work)
            runOnUiThread{
                if(isDestroyed || token!=epoch)return@runOnUiThread
                result.onSuccess{status.visibility=View.GONE;done(it)}.onFailure{
                    status.text="Could not load. "+(it.message?:"Try again.")
                    body.addView(action("Retry",retry))
                }
            }
        }
    }
    private fun net(url:String,post:JSONObject?=null):String{
        require(url.startsWith("https://"))
        val c=URL(url).openConnection() as HttpURLConnection
        try{
            c.connectTimeout=12000;c.readTimeout=18000
            c.setRequestProperty("User-Agent","YURO-Native/1.0")
            c.setRequestProperty("Accept","application/json, text/html, */*")
            if(post!=null){c.requestMethod="POST";c.doOutput=true;c.setRequestProperty("Content-Type","application/json");c.outputStream.use{it.write(post.toString().toByteArray(Charsets.UTF_8))}}
            val code=c.responseCode
            if(code !in 200..299)throw IllegalStateException("Server returned HTTP "+code)
            return c.inputStream.bufferedReader().use{it.readText()}
        }finally{c.disconnect()}
    }
    private fun gql(query:String,vars:JSONObject=JSONObject()):JSONObject{
        val key=query+vars.toString()
        synchronized(apiCache){apiCache[key]?.let{if(System.currentTimeMillis()-it.first<180000)return it.second}}
        val obj=JSONObject(net("https://graphql.anilist.co",JSONObject().put("query",query).put("variables",vars)))
        val data=obj.optJSONObject("data")?:throw IllegalStateException(obj.optJSONArray("errors")?.optJSONObject(0)?.optString("message")?:"Catalogue unavailable")
        synchronized(apiCache){if(apiCache.size>48)apiCache.clear();apiCache[key]=System.currentTimeMillis() to data}
        return data
    }
    private fun JSONObject.clean(k:String)=optString(k,"").let{if(it=="null")"" else it}
    private fun media(o:JSONObject):Media{
        val t=o.optJSONObject("title")?:JSONObject()
        val img=o.optJSONObject("coverImage")?:JSONObject()
        val type=o.optString("type")
        val ep=o.optInt("episodes",0).takeIf{it>0}?:max(1,(o.optJSONObject("nextAiringEpisode")?.optInt("episode")?:2)-1)
        val links=o.optJSONArray("externalLinks")?:JSONArray()
        return Media(o.optInt("id"),type,t.clean("english").ifEmpty{t.clean("romaji").ifEmpty{t.clean("native")}},t.clean("romaji"),
            img.clean("extraLarge").ifEmpty{img.clean("large")},o.clean("bannerImage"),Jsoup.parse(o.clean("description")).text(),
            o.optInt("averageScore"),if(type=="MANGA")o.optInt("chapters",0) else ep,o.clean("format"),o.clean("status"),
            (0 until links.length()).mapNotNull{links.optJSONObject(it)?.let{v->v.clean("site") to v.clean("url")}},o)
    }
    private fun catalogue(type:String,query:String="",page:Int=1,sort:String="TRENDING_DESC",genre:String=""):PageResult{
        val variables=JSONObject().put("type",type).put("page",page).put("sort",JSONArray().put(sort))
        if(query.isNotBlank())variables.put("search",query)
        if(genre.isNotBlank())variables.put("genre",genre)
        val q="query(\$type:MediaType,\$page:Int,\$sort:[MediaSort],\$search:String,\$genre:String){Page(page:\$page,perPage:20){pageInfo{hasNextPage} media(type:\$type,sort:\$sort,search:\$search,genre:\$genre,isAdult:false){"+fields+"}}}"
        val p=gql(q,variables).getJSONObject("Page")
        val a=p.getJSONArray("media")
        return PageResult((0 until a.length()).mapNotNull{a.optJSONObject(it)?.let(::media)},p.getJSONObject("pageInfo").optBoolean("hasNextPage"))
    }
    private fun image(url:String,iv:ImageView,badge:TextView?=null,reader:Boolean=false){
        iv.tag=url;if(url.isBlank())return
        fun put(b:Bitmap){if(iv.tag!=url||isDestroyed)return;iv.setImageBitmap(b)
            if(badge!=null){val isLight=NativeImage.light(b);badge.setTextColor(if(isLight)Color.BLACK else Color.WHITE);badge.background=round(if(isLight)0xeef5f5f5.toInt() else 0xdd111111.toInt(),10)}
            if(reader)iv.adjustViewBounds=true
        }
        cache.get(url)?.let{put(it);return}
        images.execute{
            val result=runCatching{
                require(url.startsWith("https://"))
                val c=URL(url).openConnection() as HttpURLConnection
                try{c.connectTimeout=12000;c.readTimeout=20000;c.setRequestProperty("User-Agent","YURO-Native/1.0")
                    if(reader)c.setRequestProperty("Referer","https://weebcentral.com/")
                    if(c.responseCode !in 200..299)error("Image unavailable")
                    val bytes=c.inputStream.use{input->
                        val out=java.io.ByteArrayOutputStream();val buf=ByteArray(8192);var total=0
                        while(true){val n=input.read(buf);if(n<0)break;total+=n;require(total<=16*1024*1024);out.write(buf,0,n)};out.toByteArray()
                    }
                    val opts=BitmapFactory.Options().apply{inJustDecodeBounds=true}
                    BitmapFactory.decodeByteArray(bytes,0,bytes.size,opts)
                    var sample=1;val limit=if(reader)2400 else 700
                    while(max(opts.outWidth,opts.outHeight)/sample>limit*2)sample*=2
                    BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply{inSampleSize=sample})?:error("Image unavailable")
                }finally{c.disconnect()}
            }
            result.onSuccess{b->if(!reader)cache.put(url,b);runOnUiThread{put(b)}}.onFailure{runOnUiThread{if(iv.tag==url&&reader){iv.contentDescription="Image unavailable; tap Retry page";iv.setBackgroundColor(0xff262626.toInt())}}}
        }
    }
    private fun card(m:Media,open:()->Unit):LinearLayout{
        val c=col().apply{isClickable=true;isFocusable=true;contentDescription=m.title;setOnClickListener{open()}}
        val f=FrameLayout(this).apply{background=round(surface,18);clipToOutline=true}
        val iv=ImageView(this).apply{scaleType=ImageView.ScaleType.CENTER_CROP}
        f.addView(iv,FrameLayout.LayoutParams(-1,-1))
        val b=label(if(m.score>0)String.format(java.util.Locale.US,"%.1f",m.score/10.0) else m.format,12,Color.WHITE,true).apply{
            background=round(0xdd111111.toInt(),10);setPadding(dp(8),dp(5),dp(8),dp(5))}
        f.addView(b,FrameLayout.LayoutParams(-2,-2,Gravity.TOP or Gravity.START).apply{setMargins(dp(8),dp(8),0,0)})
        c.addView(f,LinearLayout.LayoutParams(-1,dp(212)));image(m.cover,iv,b)
        gap(c,8);c.addView(label(m.title,15,fg,true).apply{maxLines=2;ellipsize=android.text.TextUtils.TruncateAt.END})
        gap(c,4);c.addView(label(m.format.replace('_',' ')+" · "+m.status.replace('_',' ').lowercase().replaceFirstChar{it.uppercase()},11,muted))
        return c
    }
    private fun grid(list:List<Media>,parent:LinearLayout=body,open:(Media)->Unit={detail(it)}){
        if(list.isEmpty()){parent.addView(label("No results.",15,muted));return}
        val columns=if(resources.configuration.screenWidthDp>=650)4 else 2
        list.chunked(columns).forEach{items->
            val line=row().apply{gravity=Gravity.TOP}
            for(i in 0 until columns){val child=if(i<items.size)card(items[i]){open(items[i])} else View(this)
                line.addView(child,LinearLayout.LayoutParams(0,-2,1f).apply{if(i>0)marginStart=dp(12)})}
            parent.addView(line);gap(parent,18)
        }
    }
    private fun home(){
        val token=reset("YURO  /  OTAKU")
        body.addView(label("Discover something new.",28,fg,true));gap(body,8)
        body.addView(label("Anime, manga & your own collection.",14,muted));gap(body,16)
        horizontal(body,action("Airing schedule"){schedule()},action("Direct player"){directDialog()})
        val h=readItems("history")
        if(h.isNotEmpty()){heading("Continue exploring");grid(h.take(2))}
        heading("Trending anime")
        val status=waitText()
        task(token,status,{catalogue("ANIME").list to catalogue("MANGA").list},{(a,m)->
            grid(a.take(8));body.addView(action("All anime"){showTab(1)})
            heading("Popular manga");grid(m.take(8));body.addView(action("All manga"){showTab(2)})
        },::home)
    }
    private fun browse(){
        val type=if(tab==2)"MANGA" else "ANIME"
        val token=reset(if(tab==2)"Manga" else "Anime")
        if(searchText.isNotBlank())body.addView(label("Results for “"+searchText+"”",18,fg,true))
        horizontal(body,action("Sort: "+sort.substringBefore('_').lowercase()){sortDialog()},action(if(genre.isEmpty())"All genres" else genre){genreDialog()})
        gap(body,14)
        val status=waitText();val target=body;val q=searchText;val s=sort;val g=genre
        fun fetchPage(n:Int){
            task(token,status,{catalogue(type,q,n,s,g)},{r->
                grid(r.list,target)
                if(r.more){lateinit var more:TextView;more=action("Load more"){target.removeView(more);status.visibility=View.VISIBLE;status.text="Loading…";fetchPage(n+1)};target.addView(more)}
            },::browse)
        }
        fetchPage(1)
    }
    private fun sortDialog(){
        val options=arrayOf("Trending","Popularity","Highest rated","Recently updated","Title")
        val values=arrayOf("TRENDING_DESC","POPULARITY_DESC","SCORE_DESC","UPDATED_AT_DESC","TITLE_ROMAJI")
        AlertDialog.Builder(this).setTitle("Sort").setItems(options){_,i->sort=values[i];browse()}.show()
    }
    private fun genreDialog(){
        val options=arrayOf("All genres","Action","Adventure","Comedy","Drama","Fantasy","Horror","Mystery","Romance","Sci-Fi","Slice of Life","Sports","Supernatural","Thriller")
        AlertDialog.Builder(this).setTitle("Genre").setItems(options){_,i->genre=if(i==0)"" else options[i];browse()}.show()
    }
    private fun searchDialog(){
        val input=EditText(this).apply{hint="Anime or manga title";setSingleLine(true);inputType=InputType.TYPE_CLASS_TEXT;setText(searchText)}
        AlertDialog.Builder(this).setTitle("Search").setView(input).setPositiveButton("Anime"){_,_->tab=1;searchText=input.text.toString().trim();browse()}
            .setNeutralButton("Manga"){_,_->tab=2;searchText=input.text.toString().trim();browse()}.setNegativeButton("Cancel",null).show()
    }
    private fun readItems(key:String):List<Media>{
        val a=runCatching{JSONArray(prefs.getString(key,"[]"))}.getOrDefault(JSONArray())
        return (0 until a.length()).mapNotNull{runCatching{media(a.getJSONObject(it))}.getOrNull()}
    }
    private fun saveItems(key:String,list:List<Media>){
        val a=JSONArray();list.take(150).forEach{a.put(it.raw)};prefs.edit().putString(key,a.toString()).apply()
    }
    private fun bookmark(m:Media):Boolean{
        val list=readItems("saved");val exists=list.any{it.id==m.id}
        saveItems("saved",if(exists)list.filter{it.id!=m.id} else listOf(m)+list)
        return !exists
    }
    private fun history(m:Media){saveItems("history",listOf(m)+readItems("history").filter{it.id!=m.id})}
    private fun library(){
        reset("Library")
        heading("Watchlist");grid(readItems("saved"))
        heading("History");grid(readItems("history"))
        body.addView(action("Clear history"){AlertDialog.Builder(this).setMessage("Clear viewing history?").setPositiveButton("Clear"){_,_->saveItems("history",emptyList());library()}.setNegativeButton("Cancel",null).show()})
    }
    private fun restoreTab(){when(tab){0->home();1,2->browse();3->library();else->settings()}}
    private fun detail(m:Media,back:()->Unit=::restoreTab){
        reset("Details",false,back=back)
        val hero=ImageView(this).apply{scaleType=ImageView.ScaleType.CENTER_CROP;background=round(surface,20);clipToOutline=true}
        body.addView(hero,LinearLayout.LayoutParams(-1,dp(240)));image(m.banner.ifEmpty{m.cover},hero)
        gap(body,16);body.addView(label(m.title,28,fg,true));gap(body,6)
        body.addView(label(m.format.replace('_',' ')+"  •  "+m.status.replace('_',' ')+"  •  "+if(m.score>0)"Rating "+m.score/10.0 else "Unrated",13,muted))
        gap(body,14)
        lateinit var save:TextView
        save=action(if(readItems("saved").any{it.id==m.id})"Saved ✓" else "+ Watchlist"){save.text=if(bookmark(m))"Saved ✓" else "+ Watchlist"}
        horizontal(body,action(if(m.type=="MANGA")"Read chapters" else "Play episode"){
            if(m.type=="MANGA")chapters(m) else episodeDialog(m)
        },save)
        heading("Synopsis");body.addView(label(m.description.ifBlank{"No synopsis available."},15,fg).apply{setLineSpacing(dp(4).toFloat(),1f)})
        if(m.type=="ANIME"){heading("Episodes")
            val last=prefs.getInt("ep_"+m.id,1)
            body.addView(action("Continue · episode "+last){watch(m,last,0,prefs.getString("audio","sub")?:"sub")})
            val n=m.units.coerceIn(1,2000);body.addView(action("Choose episode (1–"+n+")"){episodeDialog(m)})
        }
        if(m.links.isNotEmpty()){heading("External sources")
            m.links.filter{it.second.startsWith("https://")}.take(12).forEach{(name,url)->body.addView(action(name){openExternal(url)});gap(body,8)}
        }
    }
    private fun episodeDialog(m:Media){
        val input=EditText(this).apply{inputType=InputType.TYPE_CLASS_NUMBER;setText(prefs.getInt("ep_"+m.id,1).toString());hint="Episode"}
        val d=AlertDialog.Builder(this).setTitle("Episode number").setView(input).setPositiveButton("Play",null).setNegativeButton("Cancel",null).create()
        d.setOnShowListener{d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
            val ep=input.text.toString().toIntOrNull()
            if(ep==null||ep<1||ep>m.units.coerceAtLeast(1)){input.error="Enter an episode from 1 to "+m.units.coerceAtLeast(1)}else{d.dismiss();watch(m,ep,prefs.getInt("server",0),prefs.getString("audio","sub")?:"sub")}
        }};d.show()
    }
    private val servers=listOf("AniLink","VidNest","AniXo","MegaVid")
    private fun stream(m:Media,ep:Int,server:Int,audio:String)=when(server){
        0->"https://anilink.cc/watch/"+m.id+"/"+ep+"?variant="+audio
        1->"https://vidnest.fun/anime/"+m.id+"/"+ep+"/"+audio
        2->"https://anixo.buzz/embed/ani/"+m.id+"/"+ep+"/"+audio+"?color=%23ffffff"
        else->"https://megavid.buzz/ani/"+m.id+"/"+ep+"/"+audio+"?color=%23ffffff&autoplay=true"
    }
    @Suppress("SetJavaScriptEnabled")
    private fun watch(m:Media,ep:Int,s:Int,audio:String){
        val server=s.coerceIn(0,3);val a=if(audio=="dub")"dub" else "sub"
        history(m);prefs.edit().putInt("ep_"+m.id,ep).putInt("server",server).putString("audio",a).apply()
        reset("Episode "+ep,false,false){detail(m)}
        val url=stream(m,ep,server,a)
        val info=label(m.title+"  •  "+servers[server],14,fg,true);body.addView(info);gap(body,10)
        val w=WebView(this);web=w
        w.setBackgroundColor(Color.BLACK);w.settings.apply{
            javaScriptEnabled=true;domStorageEnabled=true;mediaPlaybackRequiresUserGesture=true
            allowFileAccess=false;allowContentAccess=false;javaScriptCanOpenWindowsAutomatically=false
            setSupportMultipleWindows(false);mixedContentMode=WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        val host=Uri.parse(url).host
        w.webViewClient=object:WebViewClient(){
            override fun shouldOverrideUrlLoading(view:WebView,request:WebResourceRequest):Boolean{
                if(!request.isForMainFrame)return false
                val u=request.url
                return u.scheme!="https" || u.host!=host
            }
            override fun onReceivedError(view:WebView,request:WebResourceRequest,error:WebResourceError){
                if(request.isForMainFrame)info.text="Provider unavailable. Try another server."
            }
        }
        w.webChromeClient=object:WebChromeClient(){
            override fun onShowCustomView(view:View,callback:CustomViewCallback){startFullscreen(view,callback)}
            override fun onHideCustomView(){endFullscreen()}
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(w,false)
        body.addView(w,LinearLayout.LayoutParams(-1,0,1f))
        gap(body,8)
        horizontal(body,action("Server "+(server+1)){AlertDialog.Builder(this).setTitle("Video source").setItems(servers.toTypedArray()){_,i->watch(m,ep,i,a)}.show()},action(a.uppercase()){watch(m,ep,server,if(a=="sub")"dub" else "sub")})
        gap(body,8)
        horizontal(body,action("Previous"){if(ep>1)watch(m,ep-1,server,a)},action("Next"){if(ep<m.units)watch(m,ep+1,server,a)},action("Open source"){openExternal(url)})
        w.loadUrl(url)
    }
    private fun startFullscreen(v:View,cb:WebChromeClient.CustomViewCallback){
        if(custom!=null){cb.onCustomViewHidden();return}
        custom=v;customCallback=cb;oldOrientation=requestedOrientation
        (v.parent as? android.view.ViewGroup)?.removeView(v)
        root.addView(v,FrameLayout.LayoutParams(-1,-1));shell.visibility=View.GONE
        requestedOrientation=android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        if(Build.VERSION.SDK_INT>=30)window.insetsController?.hide(WindowInsets.Type.systemBars())
        else window.decorView.systemUiVisibility=5894
    }
    private fun endFullscreen(){
        val v=custom?:return
        root.removeView(v);shell.visibility=View.VISIBLE;custom=null
        customCallback?.onCustomViewHidden();customCallback=null
        requestedOrientation=oldOrientation
        if(Build.VERSION.SDK_INT>=30)window.insetsController?.show(WindowInsets.Type.systemBars())
        else window.decorView.systemUiVisibility=0
    }
    private fun directDialog(){
        val input=EditText(this).apply{hint="https://…/video.mp4 or stream.m3u8";inputType=InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI}
        val d=AlertDialog.Builder(this).setTitle("Native video player").setView(input).setPositiveButton("Play",null).setNegativeButton("Cancel",null).create()
        d.setOnShowListener{d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{
            val url=input.text.toString().trim()
            if(!url.startsWith("https://")||Uri.parse(url).host.isNullOrBlank())input.error="Enter an HTTPS media URL"
            else{d.dismiss();direct(url)}
        }};d.show()
    }
    private fun direct(url:String){
        reset("Native player",false,false,::home)
        val status=label("Opening media…",14,muted);body.addView(status);gap(body,10)
        val view=PlayerView(this).apply{useController=true;setBackgroundColor(Color.BLACK)}
        body.addView(view,LinearLayout.LayoutParams(-1,0,1f))
        val p=ExoPlayer.Builder(this).build();player=p;view.player=p
        p.addListener(object:Player.Listener{
            override fun onPlaybackStateChanged(state:Int){status.text=when(state){Player.STATE_BUFFERING->"Buffering…";Player.STATE_READY->"Ready";Player.STATE_ENDED->"Finished";else->"Opening media…"}}
            override fun onPlayerError(error:PlaybackException){status.text="Playback failed: "+error.errorCodeName}
        })
        p.setMediaItem(MediaItem.fromUri(url));p.prepare();p.playWhenReady=true
        gap(body,8);horizontal(body,action("Rotate"){requestedOrientation=if(resources.configuration.orientation==Configuration.ORIENTATION_LANDSCAPE)android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE},action("Retry"){direct(url)})
    }
    private fun openExternal(url:String){if(!url.startsWith("https://"))return;runCatching{startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(url)))}.onFailure{Toast.makeText(this,"No browser available",Toast.LENGTH_SHORT).show()}}
    private fun chapters(m:Media){
        val token=reset("Chapters",false,back={detail(m)})
        body.addView(label(m.title,22,fg,true));gap(body,12);val status=waitText()
        val title=m.roman.ifBlank{m.title}
        task(token,status,{
            val u="https://weebcentral.com/search/data?author=&text="+URLEncoder.encode(title,"UTF-8")+"&sort=Best+Match&order=Descending&official=Any&anime=Any&adult=False"
            val doc=Jsoup.parse(net(u),"https://weebcentral.com")
            val candidates=doc.select("a[href*=/series/]").mapNotNull{a->
                val id=Regex("/series/([0-9A-Za-z]{8,})").find(a.attr("href"))?.groupValues?.get(1)
                val name=a.text().trim().ifBlank{a.selectFirst("img")?.attr("alt")?.removeSuffix(" cover")?:""}
                if(id==null||name.isBlank())null else id to name
            }.distinctBy{it.first}
            if(candidates.isEmpty())error("No matching manga from the provider.")
            candidates
        },{matches->
            body.addView(label("Choose the matching series",14,muted));gap(body,10)
            matches.take(20).forEach{(id,name)->body.addView(action(name){chapterList(m,id)});gap(body,8)}
        },{chapters(m)})
        gap(body,12);body.addView(action("Open provider website"){openExternal("https://weebcentral.com")})
    }
    private fun chapterList(m:Media,id:String){
        val token=reset("Chapter list",false,back={chapters(m)})
        body.addView(label(m.title,22,fg,true));gap(body,10);val status=waitText()
        task(token,status,{
            val base="https://weebcentral.com/series/"+id
            val html=runCatching{net(base+"/full-chapter-list")}.getOrElse{net(base)}
            val doc=Jsoup.parse(html,base)
            val result=doc.select("a[href*=/chapters/]").mapNotNull{a->
                val cid=Regex("/chapters/([0-9A-Za-z]{8,})").find(a.attr("href"))?.groupValues?.get(1)
                val title=a.text().substringBefore("Last Read").trim()
                val num=Regex("(?i)(?:chapter|ch\\.?|episode)\\s*(\\d+(?:\\.\\d+)?)").find(title)?.groupValues?.get(1)?.toDoubleOrNull()?:0.0
                if(cid==null)null else Chapter(cid,title.ifBlank{"Chapter"},num)
            }.distinctBy{it.id}.sortedByDescending{it.number}
            if(result.isEmpty())error("No chapter links returned.")
            result
        },{list->
            val resume=prefs.getString("chapter_"+m.id,"")
            list.firstOrNull{it.id==resume}?.let{ch->body.addView(action("Resume "+ch.title){reader(m,id,list,list.indexOf(ch),prefs.getInt("page_"+ch.id,0))});gap(body,12)}
            list.forEachIndexed{i,ch->body.addView(action(ch.title){reader(m,id,list,i,0)});gap(body,7)}
        },{chapterList(m,id)})
    }
    private fun reader(m:Media,series:String,chapters:List<Chapter>,index:Int,start:Int){
        val ch=chapters[index]
        val token=reset(ch.title,false,false,{chapterList(m,series)})
        val controls=row();body.addView(controls)
        val pane=FrameLayout(this).apply{setBackgroundColor(Color.BLACK)}
        body.addView(pane,LinearLayout.LayoutParams(-1,0,1f))
        val status=label("Loading pages…",14,Color.WHITE).apply{gravity=Gravity.CENTER}
        pane.addView(status,FrameLayout.LayoutParams(-1,-1))
        val iv=ImageView(this).apply{scaleType=if(readerFit)ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.CENTER_CROP}
        pane.addView(iv,FrameLayout.LayoutParams(-1,-1));iv.visibility=View.GONE
        worker.execute{
            val result=runCatching{
                val u="https://weebcentral.com/chapters/"+ch.id+"/images?is_prev=False&current_page=1&reading_style=long_strip"
                val d=Jsoup.parse(net(u),"https://weebcentral.com")
                val urls=d.select("img").mapNotNull{im->
                    val attr=listOf("src","data-src","data-lazy-src").firstOrNull{im.hasAttr(it)&&im.attr(it).isNotBlank()}
                    attr?.let{im.absUrl(it)}
                }.filter{it.startsWith("https://")&&!Regex("avatar|logo|icon|brand",RegexOption.IGNORE_CASE).containsMatchIn(it)&&Regex("\\.(jpe?g|png|webp|gif)(\\?|$)",RegexOption.IGNORE_CASE).containsMatchIn(it)}.distinct()
                if(urls.isEmpty())error("Provider returned no readable pages.")
                urls
            }
            runOnUiThread{
                if(token!=epoch||isDestroyed)return@runOnUiThread
                result.onFailure{status.text=it.message+"\nOpen the provider or retry.";body.addView(action("Retry"){reader(m,series,chapters,index,start)});body.addView(action("Open chapter"){openExternal("https://weebcentral.com/chapters/"+ch.id)})}
                result.onSuccess{urls->
                    status.visibility=View.GONE;iv.visibility=View.VISIBLE
                    var page=start.coerceIn(0,urls.lastIndex)
                    val counter=label("",14,fg,true).apply{gravity=Gravity.CENTER}
                    fun render(){
                        counter.text=(page+1).toString()+" / "+urls.size
                        prefs.edit().putString("chapter_"+m.id,ch.id).putInt("page_"+ch.id,page).apply();history(m)
                        iv.setImageDrawable(null);image(urls[page],iv,reader=true)
                    }
                    controls.addView(action("‹"){if(page>0){page--;render()}},LinearLayout.LayoutParams(0,-2,1f))
                    controls.addView(counter,LinearLayout.LayoutParams(0,-2,1f))
                    controls.addView(action("›"){if(page<urls.lastIndex){page++;render()}},LinearLayout.LayoutParams(0,-2,1f))
                    iv.setOnTouchListener(object:View.OnTouchListener{
                        var x=0f
                        override fun onTouch(v:View,e:android.view.MotionEvent):Boolean{
                            if(e.action==MotionEvent.ACTION_DOWN){x=e.x;return true}
                            if(e.action==MotionEvent.ACTION_UP){val delta=e.x-x;if(delta>dp(50)&&page>0){page--;render()}else if(delta< -dp(50)&&page<urls.lastIndex){page++;render()}else v.performClick();return true};return true
                        }
                    })
                    gap(body,8);horizontal(body,action("Previous ch."){if(index+1<chapters.size)reader(m,series,chapters,index+1,0)},action("Next ch."){if(index>0)reader(m,series,chapters,index-1,0)})
                    gap(body,8);horizontal(body,action("Fit / fill"){readerFit=!readerFit;prefs.edit().putBoolean("readerFit",readerFit).apply();iv.scaleType=if(readerFit)ImageView.ScaleType.FIT_CENTER else ImageView.ScaleType.CENTER_CROP},action("Retry page"){render()})
                    render()
                }
            }
        }
    }
    private fun schedule(offset:Int=0){
        val token=reset("Airing schedule",false,back=::home)
        horizontal(body,action("Previous day"){schedule(offset-1)},action("Next day"){schedule(offset+1)})
        val cal=java.util.Calendar.getInstance().apply{add(java.util.Calendar.DAY_OF_YEAR,offset);set(java.util.Calendar.HOUR_OF_DAY,0);set(java.util.Calendar.MINUTE,0);set(java.util.Calendar.SECOND,0);set(java.util.Calendar.MILLISECOND,0)}
        val start=cal.timeInMillis/1000
        body.addView(label(java.text.DateFormat.getDateInstance().format(cal.time),18,fg,true));gap(body,12);val status=waitText()
        task(token,status,{
            val q="query(\$start:Int,\$end:Int){Page(perPage:50){airingSchedules(airingAt_greater:\$start,airingAt_lesser:\$end,sort:TIME){episode airingAt media{"+fields+" isAdult}}}}"
            val a=gql(q,JSONObject().put("start",start).put("end",start+86400)).getJSONObject("Page").getJSONArray("airingSchedules")
            (0 until a.length()).mapNotNull{i->a.optJSONObject(i)?.let{o->o.optJSONObject("media")?.takeUnless{it.optBoolean("isAdult")}?.let{Triple(media(it),o.optInt("episode"),o.optLong("airingAt"))}}}
        },{items->
            if(items.isEmpty())body.addView(label("No scheduled entries.",14,muted))
            items.forEach{(m,e,time)->body.addView(action(java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(time*1000))+" · "+m.title+" · Ep "+e){detail(m){schedule(offset)}});gap(body,8)}
        },{schedule(offset)})
    }
    private fun settings(){
        reset("Settings")
        heading("Appearance")
        body.addView(action(if(light)"Theme: Light" else "Theme: Dark"){light=!light;prefs.edit().putBoolean("light",light).apply();settings()})
        gap(body,10);body.addView(action(if(readerFit)"Reader fit: Fit" else "Reader fit: Fill"){readerFit=!readerFit;prefs.edit().putBoolean("readerFit",readerFit).apply();settings()})
        heading("Playback")
        body.addView(action("Default audio: "+(prefs.getString("audio","sub")?:"sub").uppercase()){val a=if(prefs.getString("audio","sub")=="sub")"dub" else "sub";prefs.edit().putString("audio",a).apply();settings()})
        gap(body,10);body.addView(action("Direct media player"){directDialog()})
        heading("Storage");body.addView(action("Clear image cache"){cache.evictAll();Toast.makeText(this,"Memory cache cleared",Toast.LENGTH_SHORT).show()})
        heading("About");body.addView(label("YURO Native • 1.0 preview\nNative Kotlin screens, C++ artwork contrast, Media3 playback. Embedded sources depend on their own web players.",14,muted))
    }
    override fun onBackPressed(){
        if(custom!=null){endFullscreen();return}
        val back=returnAction
        if(back!=null){requestedOrientation=android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED;back()}
        else if(tab!=0)showTab(0) else super.onBackPressed()
    }
    override fun onPause(){super.onPause();player?.pause();web?.onPause()}
    override fun onResume(){super.onResume();web?.onResume()}
    override fun onDestroy(){player?.release();web?.destroy();worker.shutdownNow();images.shutdownNow();super.onDestroy()}
}

class NavGlyph(context:Context,private val which:Int,private val tint:Int):View(context){
    private val p=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=tint;style=Paint.Style.STROKE;strokeWidth=1.7f;strokeCap=Paint.Cap.ROUND;strokeJoin=Paint.Join.ROUND}
    override fun onDraw(c:Canvas){
        super.onDraw(c);c.save();c.scale(width/24f,height/24f)
        fun path(vararg xy:Float){val v=Path();v.moveTo(xy[0],xy[1]);var i=2;while(i<xy.size){v.lineTo(xy[i],xy[i+1]);i+=2};c.drawPath(v,p)}
        when(which){
            0->{path(3f,10f,12f,3f,21f,10f,21f,21f,15f,21f,15f,14f,9f,14f,9f,21f,3f,21f,3f,10f)}
            1->{c.drawRoundRect(2f,4f,22f,20f,4f,4f,p);path(10f,8f,16f,12f,10f,16f,10f,8f)}
            2->{path(12f,6f,7f,3f,2f,4f,2f,19f,7f,18f,12f,21f,17f,18f,22f,19f,22f,4f,17f,3f,12f,6f,12f,21f)}
            3->{path(6f,3f,18f,3f,18f,21f,12f,17f,6f,21f,6f,3f)}
            else->{c.drawCircle(12f,12f,7f,p);c.drawCircle(12f,12f,2.5f,p);for(i in 0..7){val a=i*Math.PI/4;c.drawLine((12+7*kotlin.math.cos(a)).toFloat(),(12+7*kotlin.math.sin(a)).toFloat(),(12+10*kotlin.math.cos(a)).toFloat(),(12+10*kotlin.math.sin(a)).toFloat(),p)}}
        };c.restore()
    }
}
