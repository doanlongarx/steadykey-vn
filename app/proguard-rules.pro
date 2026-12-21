# ProGuard rules for SteadyKey VN
# Stage 1 release minification is disabled; keep rules for IME and accessibility.
-keep class com.steadykey.vn.ime.SteadyKeyImeService { *; }
-keep class com.steadykey.vn.ui.SetupActivity { *; }
