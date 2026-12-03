#!/system/bin/sh
ui_print "=============================================="
ui_print " Starlight Camera — sweet / sweetin HAL Helper"
ui_print " Credits: Starlight"
ui_print "=============================================="
ui_print "- Preserves stock com.oplus.camera completely"
ui_print "- Enforces Android 91-char PROP_VALUE_MAX guard"
ui_print "- Enables CamX aux & privapp whitelist for com.starlight.camera"
set_perm "$MODPATH/post-fs-data.sh" 0 0 0755
