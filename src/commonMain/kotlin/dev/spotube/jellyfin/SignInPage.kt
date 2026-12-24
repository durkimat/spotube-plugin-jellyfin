package dev.spotube.jellyfin

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive

@Serializable
data class SignInForm(val server: String, val user: String, val password: String)

/** Puts a message on the page that is already open. */
fun showError(message: String): String =
    "document.getElementById('error').textContent = ${JsonPrimitive(message)}; 1"

fun signInPage(): String = """
<!DOCTYPE html>
<html>
<head>
<meta charset="utf-8" />
<meta name="viewport" content="width=device-width, initial-scale=1" />
<title>Sign in to Jellyfin</title>
<style>
  body { font-family: system-ui, sans-serif; background: #121212; color: #eee; padding: 24px; max-width: 420px; margin: 0 auto; }
  h2 { margin-top: 0; }
  label { display: block; margin: 14px 0 6px; font-weight: 600; }
  input { width: 100%; box-sizing: border-box; padding: 12px; border-radius: 8px; border: 1px solid #444; background: #1e1e1e; color: #eee; font-size: 16px; }
  button { width: 100%; margin-top: 22px; padding: 14px; border: 0; border-radius: 24px; background: #7b5cd6; color: #fff; font-size: 16px; font-weight: 700; }
  p { color: #aaa; font-size: 14px; }
  .error { color: #ff8a80; }
</style>
</head>
<body>
  <h2>Sign in to your Jellyfin server</h2>
  <p id="error" class="error" role="alert"></p>
  <form id="form">
    <label for="server">Server address</label>
    <input id="server" placeholder="192.168.1.10:8096" autocapitalize="off" autocorrect="off" required />
    <label for="user">User name</label>
    <input id="user" autocapitalize="off" autocorrect="off" required />
    <label for="password">Password</label>
    <input id="password" type="password" />
    <button type="submit">Sign in</button>
  </form>
  <p>Your password is sent to your server and not kept. An address starting with http:// is not encrypted, so use it only on your own network.</p>
  <script>
    document.getElementById("form").addEventListener("submit", function (e) {
      e.preventDefault();
      document.getElementById("error").textContent = "";
      var value = JSON.stringify({
        server: document.getElementById("server").value,
        user: document.getElementById("user").value,
        password: document.getElementById("password").value
      });
      if (typeof window.sendMessage === "function") window.sendMessage(value);
    });
  </script>
</body>
</html>
""".trimIndent()
