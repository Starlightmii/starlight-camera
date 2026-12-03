#!/system/bin/sh
# Starlight Camera — Safe CamX Aux & PrivApp Whitelist Helper for sweet / sweetin
# Strictly respects Android's 91-char PROP_VALUE_MAX limit and never modifies com.oplus.camera.
# Credits: Starlight.

PKG="com.starlight.camera"

append_prop_safely() {
    PROP="$1"
    FALLBACK="$2"
    CURRENT="$(getprop "$PROP" 2>/dev/null)"

    if [ -z "$CURRENT" ]; then
        TARGET="$FALLBACK"
    else
        case ",$CURRENT," in
            *,"$PKG",*)
                return 0
                ;;
            *)
                CANDIDATE="${CURRENT},${PKG}"
                if [ "${#CANDIDATE}" -le 91 ]; then
                    TARGET="$CANDIDATE"
                else
                    TARGET="$FALLBACK"
                fi
                ;;
        esac
    fi

    if [ "${#TARGET}" -le 91 ]; then
        resetprop -n "$PROP" "$TARGET" 2>/dev/null || resetprop "$PROP" "$TARGET" 2>/dev/null
    fi
}

# 79 bytes (<= 91 max)
append_prop_safely \
    "vendor.camera.aux.packagelist" \
    "org.codeaurora.snapcam,com.android.camera,com.oplus.camera,com.starlight.camera"

# 56 bytes (<= 91 max)
append_prop_safely \
    "persist.vendor.camera.privapp.list" \
    "com.android.camera,com.oplus.camera,com.starlight.camera"
