package com.eshan.dlmanager

/** নতুন ট্যাবে যে হোম পাতা দেখায়, আর পেজ না খুললে যে এরর পাতা দেখায়। */
object StartPage {

    const val BASE = "https://start.local/"

    val HTML = """
<!doctype html>
<html lang="bn">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>নতুন ট্যাব</title>
<style>
body{margin:0;font-family:sans-serif;background:#F4F6FA;color:#1B1F2A;text-align:center}
.top{background:#1565C0;padding:36px 16px 28px}
h1{margin:0;color:#fff;font-size:24px}
p.tag{margin:6px 0 18px;color:#FFC107;font-size:14px}
form{display:flex;max-width:480px;margin:0 auto}
input{flex:1;min-width:0;padding:12px 14px;font-size:16px;border:0;border-radius:12px 0 0 12px;outline:none}
button{padding:12px 16px;border:0;background:#FFC107;font-size:16px;font-weight:bold;border-radius:0 12px 12px 0}
.grid{display:grid;grid-template-columns:repeat(2,1fr);gap:12px;padding:20px;max-width:480px;margin:0 auto}
a{display:block;background:#fff;border:1px solid #E1E6EF;border-radius:12px;padding:18px 8px;color:#1565C0;text-decoration:none;font-weight:bold}
</style>
</head>
<body>
<div class="top">
<h1>ডাউনলোড ব্রাউজার</h1>
<p class="tag">সার্চ করুন বা ওয়েবসাইটের ঠিকানা লিখুন</p>
<form onsubmit="go();return false">
<input id="q" placeholder="সার্চ বা ওয়েবসাইট" autocomplete="off">
<button type="submit">যান</button>
</form>
</div>
<div class="grid">
<a href="https://www.google.com">গুগল</a>
<a href="https://bn.wikipedia.org">উইকিপিডিয়া</a>
<a href="https://www.prothomalo.com">প্রথম আলো</a>
<a href="https://www.daraz.com.bd">দারাজ</a>
</div>
<script>
function go(){
  var q=document.getElementById('q').value.trim();
  if(!q)return;
  if(q.indexOf(' ')<0&&q.indexOf('.')>0){
    location.href=(q.indexOf('http')==0)?q:'https://'+q;
  }else{
    location.href='https://www.google.com/search?q='+encodeURIComponent(q);
  }
}
</script>
</body>
</html>
"""

    val ERROR_HTML = """
<!doctype html>
<html lang="bn">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<style>
body{margin:0;padding:48px 24px;font-family:sans-serif;background:#F4F6FA;color:#1B1F2A;text-align:center}
h2{color:#1565C0}
p{color:#5C667A;line-height:1.6}
</style>
</head>
<body>
<h2>পেজ খোলা যায়নি</h2>
<p>ইন্টারনেট সংযোগ আছে কিনা দেখুন,<br>তারপর নিচের "রিলোড" বোতাম চাপুন।</p>
</body>
</html>
"""
}
