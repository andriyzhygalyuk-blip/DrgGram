package org.telegram.messenger;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.os.SystemClock;
import android.util.Base64;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.LongBuffer;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OnnxValue;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

public class DrgVoiceAI {
  private static final String DIR_NAME = "drg_voice_ai";
  private static final String ENC_FILE = "tone_extract.onnx";
  private static final String CONV_FILE = "tone_color.onnx";
  private static final String READY_FILE = "ready.ok";

  private static final String ENC_URL =
      "https://huggingface.co/Hinotsuba/OpenVoice-ONNX-v2/resolve/main/tone_extract.onnx";
  private static final String CONV_URL =
      "https://huggingface.co/Hinotsuba/OpenVoice-ONNX-v2/resolve/main/tone_color.onnx";

  private static final long MIN_ENC_BYTES = 2_000_000L;
  private static final long MIN_CONV_BYTES = 100_000_000L;
  private static final int MODEL_SR = 22050;
  private static final int N_FFT = 1024;
  private static final int HOP = 256;
  private static final int N_BINS = 513;
  private static final int REFLECT_PAD = 384;
  private static final int TONE_DIM = 256;
  private static final int CHUNK_SAMPLES = MODEL_SR * 6;      // 6s per ONNX chunk (safe RAM on all devices)
  private static final int OVERLAP_SAMPLES = MODEL_SR / 10;   // 100ms crossfade
  private static final int MAX_CAPTURE_SAMPLES = 48000 * 600; // cap raw capture at 10 minutes
  private static volatile boolean cancelCurrentRun = false;

  private static final Object CAP_LOCK = new Object();
  private static volatile boolean capturing = false;
  private static volatile int captureSr = 48000;
  private static volatile File captureFile = null;
  private static FileOutputStream captureFos = null;
  private static int captureSamples = 0;
  private static volatile boolean downloading = false;
  private static volatile boolean roundVideoCapturing = false;

  private static final Object ORT_LOCK = new Object();
  private static OrtEnvironment ortEnv = null;
  private static OrtSession encSession = null;
  private static OrtSession convSession = null;
  private static long lastOrtUseMs = 0L;
  private static final Runnable ortIdleCloser = () -> {
    synchronized (ORT_LOCK) {
      if (SystemClock.uptimeMillis() - lastOrtUseMs >= 115_000L) {
        closeSessionsLocked();
      }
    }
  };

  // Periodic Hann window (length 1024) matching OpenVoice V2 spectrogram_torch
  private static final float[] HANN = new float[N_FFT];
  static {
    for (int i = 0; i < N_FFT; i++) {
      HANN[i] = (float) (0.5 - 0.5 * Math.cos((2.0 * Math.PI * i) / N_FFT));
    }
  }

  // Real OpenVoice V2 256-d speaker embeddings (from myshell-ai/OpenVoiceV2 base_speakers/ses)
  private static final String[] EMB_B64 = {
    // mode 1 (adult warm female, NOT jp anime/child)
    "ZLpEP9er8T0AHNK+L284PIhBCj5+N8A+cxKQPtMBej4CqI0+FONIPzu/sb4rQHY+tRgIPpRjA7/OxxK/StMlvimPnT2kutU+ahqJvbG5KL8vbyc9vgacv6Am"
      + "PD/a9Cm/5qRmv43daD0W5yW/MmWuPKhN2z75/ee+zvpQv4llyb5u9wO+jzG5PXGirz06qRM+TSE4uzm8KT+V7UW+yOS0PcK70L5X6p8+zikuvwa8ajzsf0a+"
      + "NoIMPzvhL8AqfDG+5xobP0hGED8g3tY9nScawArB8L5Uv8g+b+RkvraLdD8WNAM/thZYvfxkFr8aDQu/wnGxPth+ED9KKmM+wi16P3xHAL47fmg+PEQOv96P"
      + "bT+qtJ8+5Z/TPb0bFcDn5CI/eHsSP76lr7+HgWS+NcLWPh0A7j7PzXu/iZHGPtnMGj6P96s+IyUcvkYLh75gj9A+o/wQv+9wEL03mAo/VnThvo9wub6/BIq+"
      + "8GelvhNhUj9F+fw9kDePPdlktL4hsAG+5Y5ovuWinT6Mr0M+mEOuPk+SkbxaJ9I+3hiVvrzDKL7mU2E+GgETPwVwP735suK9ZkQVPTliAr9WirQ/k1vpvbxp"
      + "3b30xRU+VeiqvJBFFb45H38/owEwv9PuXT/YkH6/aCy8P6qCAz8cwBi/ffLcvmedFz+VTKjAwkkvPr4aST5pjxC/OzAtPXSVlb+UMV6/gHIoP/Yo6L7JFnQ+"
      + "ZIlBv+TFLL8iEv8+feugviT6L75xL0A/lbx4PluA1j7dYd69sTd4vjHHwb6KQ1s/KLeDP+h9GD/Hf5w+8qrVvdLGrD4Qv0Y+dnyYv7fw9D1j3Ba+0sjgPsCI"
      + "m78/C9y+tQOCvsl7rj6/Uhg/O3+Kv9x7hr9EZ0a/0oWRPo3XAz/AoWA/AJiKv3mlCb5WP48+HTvhvtOM/D6ZTQ0/BaoZP5FwYb8o4pQ+2sDHPt2PwT6tr9a+"
      + "GSSCvimuuT09E6S+K3jTPuIKwz/dtnU/Fl9KPmXAmz54s3m+/vS1PkUJKD7M5JC+Yr4Lv9xx8j0pKby/WVHIvws6wL45h+i+7vsDPQ0KAT+WGzK/PEhovwZM"
      + "ez+iQOM+ISbuvhjn9T58SsE9E6U6voj/3r4q6K++TYfmPiWNBr8ZzfK8t2wNv5sbB76HspA+cQeAvuQYcb4x4ro+tk51Pu0OdL5HBlQ/MP4jP6jJ0LysnUW/"
      + "znsUve1Tgz6T9MM95geWPaVfkT7hIq4+pIOKP1FEEr7NqK2+nXh2Pgngzr49pUa92bTwPp2GBT6+9U2+IXtOP75fFT8OvjU+EZ+lvhllzr3Plp6+QwHnPcC9"
      + "4j47zty9RZmEv6WYPr7t3kU+GF5kvGMrQT+LcjM9RyotPQ==",
    // mode 2 (deep velvet adult female)
    "upVAPwCuzzszRXC9BM8hvjlRvD5cxFM+C8mWPiy6mL2sbGY/gkCYPw5kbb655i0+NhxXPoDYgr4VdsK+nVSXvpLHEb5odMI+I2kQu+kHqb9/5Ta9q+xbv7F5"
      + "0z4K9wg9Zn5xvuQuqr1bCTy/gk0oP01hfD5orBG/Ex4uv9Cndr6mg2Q+UFT1vZjFhz7GmSC+ivWrvlRfPT9HpJQ+aRBRPypdQr/6kIU+MXNEv0PeSj5Qtdu9"
      + "8bUNPzTkL8AZyXG9WUUmPnXibT939bm91Q4iwJr/Er8sn+0+qvfwvkUTTz+ZlBc/4B2AvhbPdr9lzFY+IMWqPohq0b5bsD29d8+MPznvVT7rYiW9Zff7vjs1"
      + "RT/+O5c+mjpCvrSV3r8eiUQ/n9lYP74+W7/LaIW9c/OwvugEkT4ark2/bOICP/nZdT8DXDQ/ZYtDvTKkCj7t8i8+Lpu9voNWOL4bQig/02INvj+l/D3Qnc26"
      + "K6KVvqqtiD9ajQM+WSxkvtxznD570kY9rhSqPRrP0z5TBiY+SGgwvQlAgD4omxE/Z6qrPWADoTs+Tg++/4VRP83vN7w5ZXW990oKPhE12r4uC/U+W9UCv64j"
      + "g728Oo++gunDPbv61bzXJGM/MOpPvskvJj/Saba/ZzKgP7G5Jj8JyGa/W4hOv3x+FD8Ah6zAohIGP8xrVj5vLoG9t2OaPfVH378kNSa/knEhPzMicr07jtw9"
      + "GMoavQLEJ7/0o4Y+HyDnPYwe6z2w+B4/uLJEP5U9Rj9I6yo9LTfMPPeWlr4hmAk/gNcjP6XuhD8LcEo+ttw5Pm87Yj4sWni+ETmov76lwr5MbfS9h97CPm8D"
      + "nL9zvNe+p9I8vYTpBD/JiBA/H/eQv7OeIb8iryu/tfbEPnU7qT7jNrU/T1kLv3erUz6nczA/p3ygvraMFj4FOHY/CJjbPsyDrL5d7mY++smLvSKFyT7bVF6/"
      + "ut1BvjeLJD+mVC2/ynTuPu73pT8OyQo/jUwSP30JHz5+Z6S+fRflPSHCBr8bvCa/hpYivmh86b0+BOO/nqMNwHJx/r5pDwm/wMAyvnAEgr7ulzq/i7Byv0zj"
      + "Uz8t8P8+WG11vjA4BD5BxZq9H9orv2RSDL/9ZuG+UhQgPxrncr/rU1W+bHkGvWsKgT7MAJ29sr79vsZhWbvg/Qo/1ihZPdsHEL52yyE+R6jsPjZYILsXgDG/"
      + "8EHSPjX96T1cIi6+vQ5RPvqvKL6jSZU+7sCJP11mc75BrC++OdjePtwZmr0+4I48SGOmPhdrWj7O8OO+DqPjPgnZ7T4bLH09jN7ivQiawr6zlUA95fS1PXjl"
      + "2z3oTBW/jmCGvxyKe70NhrS9ICiePXgf/z5FARW+WShTPg==",
    // mode 3
    "BnzavS2qPb5SN8q9IaI5PhPvWT/ejWS+HjW1Pvy0Cz8+mPq+v2xmvuHojr7qWRC/oFGMPuxi/j0Hngc+E7ThvkAuvz07njI/cc+2P+XWvL57wwk/veUhvxrr"
      + "kL2Cyg+/ANsavjWVSD9M4iG/GruAP6MtXL7YFmQ+E7i6vlVsLz4dvIA/r3YxvR8qqD7YFL++5AqOvhG7Gj+8Kqu+yxlbP2Xf1b3pYka8c9alvpjY4j6odUy+"
      + "GDs8PoorFcDrVLO9vHzpPq9S9j5VSCa+F5cTwAqkGr+0E54+IvwHv8inLD8cyTu+Elz3Phadir4FCIo+AFBePgykdrzsjh68eKaPvuB3tj6mudA9n2RDPhOd"
      + "Tj/PaKc/kL6yvmBv/L+TUyW/8SW5PqB2u755QCG/GCXyPu33Er/Fm7W+UouOPPkrgj8x0pK/lUKhPkbWvT4b0f0+mXVzv87kaD5rX1g/xuNKv0WbVj65EDO/"
      + "/nd7PpgZgT8JTRu/aFM4Ppl9BL/SnH++fR5Mv32wpL1zz7C9jd6SvSPwpz4dvTI+ODnePviXij8DMRK9+wXOvEhaSb2lPaW+H46uPqaPkb46mxZAv9HrPnDC"
      + "IL/N5jA/ekkHv+xWu72FLRs+u1zBvhBGC77q4oe/U8OhP1KjCj+5BvM+bwKiv0MkaT4JYW/A5qSuPUITcD+CDsg9VQKnPUnmmz0beGU+O8XZvG9RrT2voTe+"
      + "qLsPvuA2Arwyskg+bFjlPhgoPr5smXc+4KtWPzKK+j6lhpy+ScjsvRDtMr/F/PA8RvPWPz/Lhj6Wt6k9QkkTv5l6zD0QecG+ktkbv45ZYT7pmfe+8Gi3Po1P"
      + "xb61Pny+vFIsvqZAwr5Cv7W8+bLcv5nPTz645aq/wwaCPR0BQj9/ESI/w2E4v0MbQb/Z8hy8GGHbvrYfGD/J1mw/rzCNPkA0Br7ym+s+b8yDP7O0Uz4ZHsy+"
      + "tFGGP4CY/z7PaUG+L/zMvvPaxD/0ii4+RmNOvgLYoL5sJJo+XXzLPmNGm78P8YO+WFCgvl4Jcz5JDE+/4NU/v4YghL+cUGS+YHhCPJmts72T60+9GZZNvvij"
      + "/z3QeAo+at2Sv1/b2j58QOQ+WC0pv4msDb1uTg6/oOi0vJXej7ss98s8oOVcv3i0PT4PJJo+aa/+vdLMnj8JKDw/ij8Dv0CGHTxF43I/cgZsPo/W3D0SOTo+"
      + "qYp0vzn4GD8LrcQ+XYOgvkwTqD5mcGo/V24hP7i5CD4cqli/SR1bPzzIvL0TO4Y+i7G+vq81T74wJK69NXm/PlF+ib2euBk/po3QvmuYcb8yZwy/DKGmu50S"
      + "Ab6Quii+UZwGvtwlnT5PfWw/NeWjvvBbLb2LePu9Zs7fPg==",
    // mode 4
    "gKmtPlOg8744bNu99d8Av9xUmD8DnWs9GmM2v+KL+b3Pewo+X29Ovjzd7b6ZcCu+ssArPhjXJj+abRM/LO02vY1Vpz2LFOY+TayEPz3BSb+lMQA+dlq8vubq"
      + "4r6FI6e/eC0+v1Y4vz0Zd6y/7eG3PnrvjD+jbt86orBSv//BmD7QUBk/nvriviDmuT+E4CU/S2zjvnBGKD8QgRu/eAEeP9OYRL+bDvY9UF8bvtJwET8MHsA+"
      + "UqxqvPWnRMB4G4c/IgZfPye8lz4Nkaq+KSY+wI/ksb8AfDI/rRMvv+/lOz84Qsw94iAiPlXvR7/4imO/na6XP+RThz64TwO/Xa1APXg0RTzV8pG+POaCPiMO"
      + "nD/IsXk+TNO9PhkWWr/PTOa9ABCSPlOLQz5gb8O9BauePygTO75CKs6/DMPzvT5a5D69UoG/Q0Ocv/KMgz8/Yz8+P+Wtv/hTxT675qO+DQ5KPjJuLL2tRKK+"
      + "iHOePga2XT/zIeG+46DGvpyKPL9q5xe//HwLv6Yq9b2iUp2+qyXLPcfqhL81aRy8EtvKPTh2DD4IukE/ItrLPQ+//z6YiDK/pujnPKgzMT6InXtA8AH+PuO+"
      + "zL5W7yo/iGw+v2wVgj4Jen0+vV6lvTWtg71RA7m+Ej5bQBAqOz/DqTi9zOtrv+YHhb5Rr5y/VQZJPnJvoT+2CG+/gp7zvvupLD/8Y6G/naiEvSb/vj7j6A2+"
      + "bzzuvuvK3r5atKE+wz/qvHcajz59kRE+PxPNP0VNEj8N7Te+Gmy1PJb2Hb+YcxK9VDIPQM+Gd78jQYi7H5whP7xPTr54XAy/evmVv9yjK74yHCA+V5IPPw+U"
      + "ur4Vdeo93zDsvhII7r0JT3e/vXgxvzfKsL6xYJC/rWvLPs0MNj9Rio8/MkAqv/A0nr4G9Lo+LMZPvyXK2zzDpss/e615PzjNdr6TdYq+UuTFP/js3D4QaDK/"
      + "hceNPs3JKT+qsSK+DzdGPZuF5T/pEW++jyV1v9KV271/3mS+NR/zPrVwmr/D+Og+k97QPpIcaD71W94+XQA7v8xRUb8SKa2+fEV6vhIgmT4B/pC/oEQiv5ho"
      + "9j5yH20/giCtv0I1cD943dC+11MzPtgJwT4mgtO+oFjQPfKx277o0R0+O7SvOzb0HD04Zxg/mfjOvnuIyT4SMBo/PY2yPZJdhL8of4W+XqWMPnxNVD7V6n8/"
      + "HeUzvykl9D5zIzk+RcBxvkNo0r19BRs+YD+RvOtkr73os3u8z98JPvOCnb6PrRk/L42UPk6+VL7GT1E+A9Tzvfswzj5MFXI/Bk+TvgAMAr5fDP2+EvOcvxAF"
      + "GT4anh+/ZTNovyzpbb42Rb4/Mi8mP/euAj8tqK89fApbPg==",
    // mode 5
    "fARJPwix+D3DB9i+WhEaP6+zu761nEQ/v1N4PnUib786Z6i+4wkHPClv4D2NVaw+SHRmP4hQUD+v2Kq7IKWYPqoQCD/8hB8/3iBxPsOYiLzwnb0+Uh/Mv8AT"
      + "hz8ojo2/wznDPcg+OT7qeoG/s+1avnuBb7+QbTO+kjBHv44eWz0T5Xs+1R/Ivmr6Dj6V9dK+7Dt2Pr3aQj8ei1c+aDJQP/I2BD71ThY/IdMYvhY0C74IK1C8"
      + "SCNsP3U9A8Ai47++pegLPzraHT5jxVw92suxvxlLVL+oQo0+XylEP59nfr641Gs+Pr4uv5KRJL8t4A8/OdYLv2DNtD9A/3K92xMoP4WvhzwlbSE/9pcKvy5N"
      + "nz9zrqY+dRSXvQAlob+As6c9FhA5P87ep78Se9O+4yNjvnjZWj8lZ66/nes3vo/xYL4lsPK+/oBgvVNb2T5Wdm2/fdhKvzXctL5wjYE++IySv6HEFr/seaW+"
      + "qysYv6uw2D5/StC+bN6ePcAP677qQao+aHKHvvc6n72TgEy9zbDHPdyA2L6VYkg/2//xvtNl674DGgu/aae8PR00Ob+T0lI/IpG6P6cJob6rnfg+MBs6PuUI"
      + "Er2GqUS+Pjv7vYz+UL96EQE/a5qkvlZw9D7gdoq/EnmXPy6s6z4+xHw97eUzvrsVsr7AIpzAu6CHv9iZuz4fofC96s2VPtMg6L8UEI++q0CuPgV+J7/I3gc/"
      + "RTyTv5rAFr9J16A8PfoTvSvSBb/CL6I9TYIvPcnvtz4ZvNw+kuFHvyJLv74780Y/r4IVP4MyED6FYfm9PFenPWUWbL2AxCg/NoSRvzPBND8YsXM7AMU7vXsS"
      + "vr9dDsY+ddiIPuYhQz/SuSg/bF1Sv+Uktb1pYyW/TqNxPvbO9T4FCES/+ckzv8MK+D4z3wq/Ixkcv0DnnT3QsBE+R9a5P0oRh7/ib4O+6FYcvg9YJj8cCP++"
      + "djJoPv2iSr68gx8/pdZRPDZMRT+1tvQ+dnMHvTOK6z6SqXq+NeMPP/JCBr/lSAG/ivgWv8/3qT5GH8y/uqqYv9XKh78PkWC/wLcOP8wUQD75lru9jMlOv8Jm"
      + "lD7SLoE/GfcjvxTXFj/CcCQ9Kds7vjVMtr1QZY6/AqUXP+mYAr/ZW82+WD9wv8sWTT+yiXg/+BymvpLbqDuVXmU+8giEvZUf7r717hI/vphXPgnzfj7HW6a/"
      + "mZ8mvthysj3Mr0c+Kj2gvoR0H7894Io/ch3UPxPvpL9pC/+7kpldP/PKT74N0E0/ovy1PuLcGb+6gJ+/6t+GPziN5D3KeY8+nMIVPvZ0EL9KqwC/+4Iqvkxz"
      + "eT87aUe/+PDHvuIhlj7TVko+7k+bvsZbaT5WzjG+bVSaPQ==",
    // mode 6
    "8wJ+P7zeKr8iIa0+O8kiP5cV4T4KMde+Vt2VvS9VJb/NZWs+1Y84v6shbr/cIK2/k1OovmWMqb73NQi/MwLIvhChjT+fUBE/vxE8P/SGFr8aSR4/LRB5vmeT"
      + "Zb0zmCy/6sozPbqcWr4x7RW+05KIPQqqUT8aamK+UNDpvVON1D1D5BM+EdGpPsfqbD//9wi+7y6jvvveXz+VqRy/e+4avVWyXr51PxS/HYM2Pb9bcT6HVMS+"
      + "HcitPgmTDMBWMZo/0mmVvePADD/65AK/+1m/v2CDHL6/N9g+Vx34PW9/NT9wJx8/94AWv8R0wL8nTRw/iyQKP21cXr1L8MM911YOPxrBjz7sKau+8Fg0PS/O"
      + "qz5F7hI/k2EEPwXKuL/k7sY+EHI2Po05073rG4W/ivxMP4aVx77Tea2/IO6RPfPWjz+4w16/kz0cvrGyxD4Qqhe+owiqvy48Bj/H99g954cavftTHL7axwq/"
      + "RftBvychHT/HNge/GopOvvtOTb8TuDU/kjsPvzt7mz2FK1Q+I0x3vhPGyD6pizA/PTBWv+MPRr+rgdI8YiUaP7galz5PI1O+c+6pvjQJMD4oC9k/19iLPlAy"
      + "Lb6RbK0+rLoqPpr04b5DHSm9JTY7vyrtpz9VwB6/UZiRP1KDAD/fwQm/N/FHvwIx3L1rkWjABA2IvdOttD7Ts0W+g/0IvzH8Q76NZLC8aQMSPgq4U708HJa+"
      + "A1c5PqpltL2NVWI+GTwFP3Dskr5TNaa9muVZP6Odxz4CqC6+VeIfPkLttr7nxYA5Y73nPwew5DxKG6g+c1wGP0UEgr99bMW+cDZzvmN/br4yKe28WEJbvtgu"
      + "T7/HaTI+q7UCv7chQT3w3To8r/ppv0SShL/HT5y9b41BP//FWD/VUJ8+4WMuv6X5N7+/Vdg91R0nvq3v7T1GB4s/IVUKPz2U+D7D15q+F6vmPggTsr5XBS6/"
      + "uFdQPh8MFD5EhZ++VDQEPp22Vz9gO8w+IFmKPLrv5j7HSKe9u866vi3Wj7+qEdI9UHgMP2pBl70fHR2/xQ6iv3BeAr+KVHm+xxK3vlUukjygzE+/um9Xv4Ya"
      + "Rz8gEcy9dl4Nvwvwvr4nRUE+g88Vv5Msjb7QOJW/ZpyrPjdVoL6DcdG+a43lvm8hH77yRKY+YiFovlRKoTwto0S+2vZyv6cART1oNFU+6wKQPQbqLb19Zt+9"
      + "dYWRvifKp77w0r4+gjQLvwAncj6V+RY/LRimPvV74r4Nwfe+8GOPP9FdHr/lMV4+73jyPsMr+r5lywc/WvXdPocKiL8zZH++C4rlvhVGNb9vNqO+58rSvcqM"
      + "JL47xKi+y+7svv6aM7/T75M+hYYpP0VVPz7AkKu+AK//ug==",
    // mode 7
    "LVcgP/1vKz+7KMO94FY0vuAmQj9/ezk+O9kbv99p0767eD8/bLahO+OqGrw1cfM8cbaDvoIGT76Q52y+qq4ZPklAQb7yrec+tPMKPgIKvz4DYXe/DG3LPkff"
      + "hL79tse++3P7vRhU+72ta0W/ucB6P4VKfD91BAG/2wikv5X5877YOty91V8Vv5DeWT9ITxC/p8ipviJZKb4zCko+dfg+Pgb4zL6Zq54+Y4NmvhGRAj/S8749"
      + "Ero3PH1EQMDuXOI++wdIP8+Q9T6tvwS/VLogwADXSL+cjWw/ShaGv9lZBT8iwow+a82tvknMRz116ue+aX7zPpMbNz4ekA4+IPtJPwxZCjy4280+mNmSP5P2"
      + "/T0hxIc/r4QjPwDGvL//jhm979mVPisivL6mZwq/q4aMPvmxhz6TnaW/uVhQPttmcT/tu4S95Xmiv+l99D4odtS9ekMCv6MYLT3sEaC+9mLBPhjqp76kwAu/"
      + "lnFIvhOhWz/dBoC/trMiv8gw/j6cOIm+tg/nvvgvpT6V+za/BfRbPvYta78cZT4+pY0av0DWKb9g9Bc+BWaDvbM0bj9AZ5a+bBDtPl4uh75YdylANSk8P81u"
      + "STyQb6e9mLztvuv6ZD9mPvs+S7sHvyEULT+VGbG+iKcYQAlAET87N1M92YQuv+g4XT9YoirA7BncvGZFNj9lbpq+bPmBv6olkb5W7Oq+NrJZv9BpK782I6u+"
      + "0wwIv6KbHL+W99U+tV8aP3BYl76sVRI/VrWoPnjUmz5jpqU7O440vfclHb5smuG9YC+SPyoRDL3ZW+u+JmzePmYVBz/bFtO+7jGDv09jdr0bIy89YxiqPhjX"
      + "T7/60IG+U4sPv7I4nT0SiqY+Fdcdv6ZuOL8ywxG/RSvWvn2Qhz4C3XU/r9/4voAJTb5Af4s+GX6ZvVwhXD6d8jW+/shnPzWJJr/jYee+VuZaP9uea72meSu/"
      + "kh+KPiCtlD6pSfc9+pePPU/wxz91+u69acPIu06eCj9CbfW+uCYcP/hg/77cKYI+CH6uPPbA9T0GmTK+Mzqvv6i8vr4pA3I9wHzBvgiC2r5Zpf++Ersnv4at"
      + "2D7zIm0+tdpqv9kuVL91/wM/i7D+vrOk+L3zY6O/WDJ1P6ZPA79sE4Y+nbofvzU9Bb6IUDo/QJccvwzqK794OAI+2YWUvgV5Gj2GDvm9Ul5bPx3qTL9FOa4+"
      + "XIsMP9JSgD9Yw4u9KaZcvvDjoj2JXeY+TMisvProgr64cE6+kO/xPtZwjD1JUkQ/dehpvgXUyz5FQyM/reGKvYzpCT7A+pg+PGEqP/0BFL085qE+Ow6zvuDu"
      + "hz5bJws/Oazgv4/OVL+/Bes+kokWPhjsEb0jokK+MHaMPg==",
    // mode 8
    "C0aCPzt0rL4lpVA+xLkSPwHy0D6OfFm+5LDzvK0BYb9y2rg8W3ROv1P+Xr+uhUS/FjL5vaxNer7rPLO+h52KPl5Scj8w/i0/xShkP/Yavb4/ZxE/sW1Pv6L6"
      + "sj5I8Cm/5gbMPfyfuL6eWEW+OwFKPvJYED+hmlg+DEWGvxsUiLyCRIo+py2+Pl8FND/bVpG+zHvsvmAPED+EenW+sFi1Pp3LG76fHxG/YWaBvqrG/z5vcDa/"
      + "rqgmP5qaEsAng3U/+UhGPspXKz/nkR6/qnnPv2Zqb74T8RA/7oN8PVp+CT/eZdg+wGhEv+KMkr/vuHM+C5/kPRL9FT5nTIM821dRP5Tnhj5ghbu+VtQgPr4K"
      + "rj6bRVM/7mefPuw29b9dzuE+F7aLPpcAG7/zCa6/6TdKP18Xnb2nKpK/rnNZPPOBjj/TDUm/CcD5PLJlYD6VzjM+9QCWv/N4AT8B++k+GvDGvixXg7406CK/"
      + "istpvzxkRj+g3cG+yx3AvVQ7TL8xu/Q+DZsnv7YiND3eXPs+Az2/PPlP8D51LQg/q7lqvztU975Hc8a953uqPvRTOr7nvjs8eymUvRuhTz4G1KE/dLNUvTNK"
      + "Cj6PvQ8+yA8bPZ6n977JPm2+ti1Fvwi4mz+AEHa/YLOdP8vjzz5JZQS/UYeHvxruqj7MvZzAV4RRvaWplD7hxRY+tSZWvjvz6b5Wi6S+U0XCPu5q575NS1w8"
      + "wqFAvtxnu77SJo8+TPwWP5vIj77ngXc+QBAAP1QxIr0BCMK8kOnAvsQrTr+fe0K+j9/UP99BnD5Nyw4+poAEP116Sr9/TaO+qZo5vzwCyj1Yt9Q7j1K4Puzt"
      + "gr/7LB29Pg2Hv5m2KL0qZI8+OPhpvxCDeb9C2S699KNOP62fQz+8noI+eiM/v4W73b4V9R49Fby0vh0VFz5hD2o/JxQ7P3iapbyHSIe+81mIPkWo6b49EgC/"
      + "z6UlPiRyHL1HGQS+C0irPbA3oD+QzfI+S7bEvOCU4j6Ya3294Twcv25GQL++plI+3BnsPsM9hzxwk0y/fHvcvy1L8r6QccO+AuKZOgfjl76z+Qa/k+Uav1AY"
      + "iD9hz549xHN0v1ELWL6R+7Y+K5WHv2xuAL4r6KO/dwoVPtq1Ir8bDb48moL/vjdTDT08qDw/UbWzvq8gNL5W1oE9NqRMv5l8+L1SrDY+KS0EPyXwa75JF4s9"
      + "PNh6vbiRU72Ly7Y+aNPmvt72KD7qZlk/DwxNP/OYBL+JUVm/HT6KP3AYBr+C/Wo+ae4ePwZ3G7+qwLU+dSQLP/5dYb82eTG+3tb4vO+XR79xcKW+23qmPNQk"
      + "jD5Mjma+zyoQv268cr8qnyE+eav4PjSKwD4KKa++wtdZvg==",
    // mode 9
    "FhMGP1UNg74rIxW+uPh+vlTthD+iuVQ+/68Iv42UM74KYlg+8uervCIXFL+jNJK+KX4MPtDNVT76kL8+eJ8rvh3FqT1EFAI/W3QdP6aGL7977gq9KgnOviWZ"
      + "ib7jBpi/mnASv1dYB73NPo6/KfjHPiyYej9j+Ge+iI5Gv/RNCD74jqA+BYudvgyQlT9KKgo/juu0vpEfHj9exTK/RqoUP0ATTL+EXCQ+KMCKvvYhFT/GEbY+"
      + "UfkRPjasRcDcRYg/C2pBP+Ab+z6GZKC+TdMuwGhckb+lLRk/QCcav/zUFj8jNV4+4SqbvPdde7+QuE2/RM9OP+VJzD6mbtK+Fo6bPutBir2YY3q+nMM1PlWw"
      + "lD+MaIM+m2i5PqMOgb9L0Io9PJGZPhMvZru80qm9Ks+BP809JLzAE8a/l/JbvoWG/z4boSq/+gmDv95LPj9Qapc9EciavzrlwD64s32+JfBrPrO7L75FwC6+"
      + "mX8oPrYQPj/eTKy+/0ihvmWsDb9tjAu/BhoRv3o9Fr5Kupm9R0IoPDlEXr8nS3o9td0dvrTlDr7jewU/2x+GPi79pD7lrt2+AZBcPYqVSj6fv0tAwb6XPhMR"
      + "hL4wUhE/4SkSvwVMLz4uqME+yObMvXHWnz1DpNy+51k/QEhkRz9m0f69nH92v9piSzwCw/a/0Xq/PdUQkz+aJDG/hTkBv8ju9ztQNJW/T37mPMWkCz5DvC++"
      + "FNwFvyMdL78IV6Y+3xOEPd5w9T0MonI+7kiiP0Dauz6gHBi+C19pvT7+7L5apy8+LdjrP3EtN79S+sm8x/kEP6F3kb5plse+Ix6FvxxJEL0pA0s+8I7aPlLX"
      + "/L69KUo9NsvHvv8GCT1omi+/X+ofv0GrIr+kKlq/d8ruPjCwDT846Gg/STwMvyaaKr0PiZc+xF8kv2ub+zyGhqM/ciNvP5YPfL6x1/29cNqiPx2blj5WGkS/"
      + "eXadPtf5AT9YXR2+bDWXPht+zz9CzJe9I14lv/OOVr1u62q+3x/nPtJzcL/Cr6U+F+JSPkcuND7MLhA+bpFjv6USEL+MJPO+WRSIviZWgj6lbIa/zA0+v43x"
      + "PT9IlD4/UpmEv5slIz+VXAW+n9dTPZAhAj7P/hK/K74fPiczA7+sCj0+n87hvanXyT03QhE/H0DSvtpxoj1Rve8+pamBPZwxKr8eWMO9qlpwPvRjlz0yrj4/"
      + "rmvpvtmUuT68vww94gPhvkxKOL1BmZE+qkItPimsojpvOmq8GhBWPgkmhr63XvQ+2NBnPuLIgL7XiRC9IRv2vSkNDj4/kCI/FqKGvtNf0L2vDJ6+TLZZv94+"
      + "Tb3o++2+OLNkvyuabL5K76o/VcYOP02Q4z43oL29zbzvPQ==",
    // mode 10
    "tVJDP6PtyT7VfFy+8ifyPnZfOz+JCmo9Sc5/vYotB79AFDE/mIQ4vWysa77ZyTs+OCzpPjeUpb7yngQ/6Dy6vmmS4DyeQ1s/4zt3vTOJiL2m/+m+SrObv3IJ"
      + "DL5Jv7U8pXgtv8cdpT7McW6/VUSLP1/A5r7krQs/IAdKvzy+Xz5D6Uk+Z/4iv9aNlT1MC8M+D9ITPKNocj6lA4i7aSgXPOpmEr4Y8hK+Rg56vNk3fD/cowA+"
      + "sgynP9LeDsD7V7c+Fgh5PnhYcT8pQAw/LGGsv49N2L62X3a+6/RRvlOnGD4TxDk/lYzmvA9uXb87YGm+e3qsv1NUaT9zwxy90XAAPi/ysD3fjqW9/3yjP3EU"
      + "pT4+l6g/lvZoPahdG8C6spM90xDDvnID672fSRy/KdSUvnsxZD5Qgqq/PaYBv5fbMj/eRVW/VX7iPDf+NT5cR1w+1YvKvhI46Dv7Kji+CZIfvyvlP7+NAqK8"
      + "yHHOvg8YFT9Jzkq/5omPPZzHvz6U2QG/uKGbv/toPz87qHo7QqxtvgXNDj3gVOW9bNujvjXmkzyHtCu+++S/PpXBVjwZYWC+HZkIPQgotj79fB0/xZwcvW32"
      + "gz6c6gC/c/wvv/vlVD/WU7E9rN4Av1M3ED9okbG/lnEZP+ImVz+5nES+DNmjvw3mHD8/gpHAqKJwvpJflD97cCg/THOxvXVILL+Fn2W/z9K+vdCJbr6Dhy2+"
      + "qZYXvm/P37527ig/sJOKvlppmL6Plg4/AWspPgAIGr+yghY+nRVOv+xudz7DGjQ/4MssP6rgDT9uioO+0yBSvxaKpj4MRo4++wx0v0MmgT+wSBc/vS1HvIyS"
      + "br8Z6AC/nmj6PVX+ebyAQm8/oJ2Cv3gzqb6DIXc+OGDHvWUKzb74xBk/pbiYv+/1vj5yroG9sk3DPpNHoL0GbZg+WI6AP79ghb95+zK/ydOWuwUIBb/o11+/"
      + "VW+rPw/CoD3PdOi9gyBGvcwfVT984fC9fgApvvaV2r4VYFW+mfiEP2ucWL+QXqI8sE2Hvuslnz7kVxm/ZcGCv3ndLT4D3d2+kliJPnDV0L3WA6a+Ji9xv1Kl"
      + "ez9yrwu/sjxAv30TCr9j090+j8FGvwyQxj5/pHG/xusuvQV8JL6P0W+9iXpwvw97pz4ecFU/fLO9vpBo3zwfsXo/KD8Zv8aLvT5DAQM/RhdiPT4Wgr7jCyY/"
      + "vdi1vSPECD9c96+9YvI6vxDVmj7PJRo/DRquPoDtPr5lBiS+cM6rP/BXqLxT5pK9nKr0vbprCb/dDMQ+1DmEPiJW0L5oiZO9VSEcvuZOdb+ZfLE9MgDlPR+O"
      + "AT/Z+wO+uGIkvl2PQr6/gnU+e2d/vlOQAT51VE2+sl/6vQ==",
    // mode 11
    "RWNVP6vR2znAcRm9kV6qPqK+zz6N/eA7vXOBvLKba79p0Gy+J9sQvzX+K79T2sq9ooXWPHHFOL1L/aW9VJ1GP6IBEz+LdSY/l9dOP0EZKr6HOQc/vf2dv2Gw"
      + "HT/5awy/WkZ1u5//rL7ozrC+J8AVPv/ZwT5Vbxk/SGjQv+2Em71gKLw+5mFSPovAvj5ZMsG+DLjhvpLuRj2bLbU9+qArP2Q7C75X28a+lkXpvhpKJD94I2i/"
      + "MrA3P/ygC8APxgs/Atj8PqKiXj+k6bK+x4flv40py754gQs/RW4zve/l8D5tNS8+XqQnv7scIb+rogq+ltZtvsHbvD5XBrQ99/lRP/lkIz6GB6G+3m3MPYd5"
      + "sT61/YQ/CYy6PbS5CcAofyw+MrS7PmKkfL/BCKC/90lSP17/9z2NrTC/p+jlvFmvVT/MfAC/8+xLPp2v6z1ZS8g+9RxjvwGywj5Kyt4+vQQqv/0+or7cCiu/"
      + "YrpFv1c2Yj/6OUK+d3wPPnFRFr9R9oo9ibsav43gyz3HkCs/TXE7Pi5M5j5KuZs+wig2vzyvVT035NS87nqjPdsm8L40HBc+lOoUPqNXCj5JDWk//Cy8vgJh"
      + "uT7daq69i33OvZ1Hsb6h9PK9vZsqv+9ZRz/AXYW/Mz2cP1Jrkj63Htq+Dhefv4SBKD8KZqTAaKPWPKHiMT43A6E+6xCyPaOgD7+7ASS/qIgRP6Oa/r78tag+"
      + "6X/3vsTcJ79bpoc+//K4PqvRj77yjhE/8E/NPaNzRb70il89pVBGv0AXjL9AYmi+KCSoPyHWwj6iyQ07nw/gPtRGm76Oyhi+jWiEvyusvT4ekQ4+SHpFPzLo"
      + "cb/6TUa9NrGYv627Lr7kXv0+or5bv1N1Db9w4S6+yCosPybO2T6Rgk8+yzBlv/UJnr77gr89x665vpHJkD6h5gA/6CVQP1sDBb8/twS+m3eMPrQH9b7H/PK9"
      + "MzWvPcNyb74Dz1a6PQN4PVfitz9Qays/POUFvvHagz60RZO732UXv/9I576Ll+E9vsCyPpOmCT4d0FO/3JzKv+Lm974RdNC+JrihPo44yL4Z75y+Rn3XvvoK"
      + "kj82TQE+1ZOGv3Smtj0H5OQ+epaTvyRIID5CP5+/46U+vpC2Gb9wrL8+shYOv0YYUT5Co3o/A92bvr1kLL4sueI++qUhv28UcL7CdZ0+CzVIP5+Tcr7dxMY9"
      + "QkUEPusAwD4oHH8+nx7ZvsxExT3puWA/2wCRP54rxL7ExX6/Dn9uP6pDvb6i3g49uP7wPm9h/b6fxaY8IiUkPzifDL8v1pu9WDbDPs3oSL/bWsq9KYfOPcr1"
      + "Fz8/apK9LXQRv61oVr8xpLo9HhZTPh7V+z4lEpq+K271vg==",
    // mode 12
    "7diGP5+k1D4vT4K+144GP79PCT+7HyY/oIHUPJzop74aHNw+NpUFP+rQZL/vfyC/tD0hPYqTkL9nEX6+a14HvxhXqT2dRCk/Z2Utvwmusb6MewK/dbH5vneh"
      + "iD6bhke//dcIvQpR0r5jabS+0x3vPidYET/woma/rRsZvzfFvL4dfQ6/SMfnPYDzhj6K7kI+LqqEvUjs8D6TbHC/b7zjPpc1Wb9Ib4w+bc8dv3ZpGT/DoI8+"
      + "oE8bP7y2P8Akj4U/b4q/Pldyhj9HH3W+E8bxvx2QpL7kjow+8raovoQJAz4vFA8/c8UMv5caxb814QK/7Y64vj7uSD+6FLG9H7iHP5Mrm7416OS9Nz+FvVWg"
      + "bz9hGpE+YbWjPrM3t7+C+ho/RxWpPr02Fr/+fiq9dkSVPnIoAj9DyaS/1Q/8vhKzIj96Zco+NJXFvocpE74yZIm+YsU0v3/Oqj5rtJ684GqjPnhmDb/lSI0+"
      + "VTKOvpburD7ibD68e56nveRkrDy2PsC+P1QbvxVdYr7//h8/UJGDvhjeor5rYoo+ZyNov5Oddr+YT1W+f788P8KaZb5aksI+cBUDPtK/hj4Vc0s/M/WhvmD6"
      + "Nz4qbXc+KBTXvEObrr0ky0A/KxQdvhJjAD9xvB6/z+nFP6P8Yj+Aqra+lX+Fv/McVD+P33zAW3pgvluCQj+J04Q9p5QRv4oq/78SsVO/93WcPkJxFL8Mmoa+"
      + "7fsrv5Aks79jqqw+l36uPmqqur48sQI/4CRUPkj2hr6n8ka9c1+Vvo64qTywHEk/SOYSP02+kT39IK69Sw0kPuHiBL8Dp9M9E/YYv6gjuj7DO6E+s/K1O5sN"
      + "XL+L0xe+ef4ivrdB9j73ED4+E+vHvusJvb8Qu2I8bwInP31UYj2gFm8+uDEvvkUlQz/PgJk9Z3bVvd/LJz3fx44+Up9EP/MsgL5tbaQ+H0PJPiNvBr49QXC/"
      + "N1bFPu6wkzxqNAa+OeeCP8zygz9didA+7wKjPi+H6j1wXXK+V5m4Po+twb1A4a69uqXRvuJpgTyv/z6/zXKpv9LuaD4fAV2/h7WivgAf4D16MEG/+l+Ev6DA"
      + "vj9CDSk+ixcfvZDxlr6adDU/5UakvsPoIL+DAoS/A5afPv1GPb+3C4k+c3jnvlyvjD73aOo+tYHSvrMAXr+NPjc9O083vD9Z8j4fX88+fSzVPdfJqL4Qhlu9"
      + "R1OcPo1dNzuSItC+ecuDv59rBT4LnSs/QOc4P/cOhj5HISu8w2/YPsDI573VGbE9jR3LPIsnvr7ltEC/KrnxvaPaKL8Pz6a+CPE0vtHgrrxXJoY+kIqhPtp9"
      + "Jb9V7AQ9dcZPv7rkXb54RlI//xOEPt2QZz6hmh+/XBw3vg=="
  };

  private static float[] getTargetEmbedding(int mode) {
    int idx = Math.max(0, Math.min(EMB_B64.length - 1, mode - 1));
    byte[] raw = Base64.decode(EMB_B64[idx], Base64.DEFAULT);
    ByteBuffer bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
    float[] out = new float[TONE_DIM];
    for (int i = 0; i < TONE_DIM; i++) {
      out[i] = bb.getFloat();
    }
    return out;
  }

  // Only true female/child/anime presets use the bright OpenVoice V2 base_speakers embeddings!
  // Male / Deep / Radio / Walkie-Talkie / Demon / Robot / Tank keep the speaker's natural chest formants
  // (never overwritten by a female MeloTTS embedding!) with studio cubic pitch + multi-band EQ + FX.
  private static boolean usesFemaleAiEmbedding(int mode) {
    return mode == 1 || mode == 2 || mode == 6 || mode == 8 || mode == 11;
  }

  // Pre-pitch applied BEFORE AI tone conversion (so OpenVoice V2 completely erases any pitch-shift artifacts!)
  private static float prePitchForMode(int mode) {
    switch (mode) {
      case 1:  return 1.00f; // Soft Female: ZERO WSOLA (preserves "sh/shch/ch" & kills chipmunk!)
      case 2:  return 1.00f; // Velvet Female: ZERO WSOLA (pure OpenVoice V2 match!)
      case 6:  return 1.24f; // Child: light lift before AI
      case 8:  return 1.48f; // Mickey Mouse: cartoon lift before AI
      case 11: return 1.18f; // Anime: light lift before AI
      default: return 1.00f;
    }
  }

  // Post-pitch applied ONLY to non-AI male/FX presets (ZERO post-pitch on Soft/Velvet Female!)
  private static float postPitchForMode(int mode) {
    switch (mode) {
      case 1:  return 1.00f; // Soft Female: ZERO post-pitch -> no chipmunk / no fakeness!
      case 2:  return 1.00f; // Velvet Female: ZERO post-pitch -> pure natural velvet!
      case 3:  return 0.94f; // Soft Male (natural warm male)
      case 4:  return 0.72f; // Deep Male (deep brutal bass)
      case 5:  return 0.94f; // Robotic (classic robot vocoder)
      case 6:  return 1.14f; // Child (light final lift)
      case 7:  return 0.87f; // Studio Radio (deep FM announcer)
      case 8:  return 1.20f; // Mickey Mouse (cartoon register)
      case 9:  return 0.62f; // Demon (sub-bass demonic)
      case 10: return 0.97f; // Walkie-Talkie (crisp radio)
      case 11: return 1.10f; // Anime (light anime lift)
      case 12: return 0.83f; // Armor Pierced (gruff tank commander)
      default: return 1.00f;
    }
  }

  private static File modelDir(Context ctx) {
    Context app = ApplicationLoader.applicationContext != null ? ApplicationLoader.applicationContext : ctx;
    return new File(app.getFilesDir(), DIR_NAME);
  }

  public static boolean isInstalled() {
    return DrgRvcEngine.isInstalled();
  }

  public static boolean isInstalled(Context ctx) {
    return DrgRvcEngine.isInstalled(ctx);
  }

  private static Context safeActivityCtx(Context ctx) {
    Context c = ctx;
    while (c instanceof ContextWrapper && !(c instanceof Activity)) {
      c = ((ContextWrapper) c).getBaseContext();
    }
    return c;
  }

  // Called whenever user selects a voice preset (idx > 0) - downloads full RVC v2 pack once
  public static void promptInstallIfNeeded(final Context rawCtx, final int targetMode, final Runnable onReady) {
    DrgRvcEngine.promptInstallIfNeeded(rawCtx, targetMode, onReady);
  }

  private static void startDownload(final Context ctx, final Runnable onReady) {
    if (downloading) return;
    downloading = true;

    final boolean[] cancelled = {false};
    DrgVoiceProgress.show(ctx, DrgLang.get("vai_downloading"), "0.0 / 153.1 MB", () -> cancelled[0] = true);

    new Thread(() -> {
      boolean ok = false;
      try {
        File dir = modelDir(ctx);
        if (!dir.exists()) dir.mkdirs();
        long estTotal = 3_258_308L + 157_200_000L;
        long[] doneRef = {0L};

        File encDst = new File(dir, ENC_FILE);
        if (!encDst.exists() || encDst.length() < MIN_ENC_BYTES) {
          ok = downloadFile(ENC_URL, encDst, MIN_ENC_BYTES, doneRef, estTotal, cancelled);
          if (!ok) throw new RuntimeException("enc download failed");
        } else {
          doneRef[0] += encDst.length();
        }

        File convDst = new File(dir, CONV_FILE);
        if (!convDst.exists() || convDst.length() < MIN_CONV_BYTES) {
          ok = downloadFile(CONV_URL, convDst, MIN_CONV_BYTES, doneRef, estTotal, cancelled);
          if (!ok) throw new RuntimeException("conv download failed");
        }

        if (!cancelled[0]) {
          File ready = new File(dir, READY_FILE);
          try (FileOutputStream fos = new FileOutputStream(ready)) {
            fos.write("ok".getBytes("UTF-8"));
          }
          ok = isInstalled(ctx);
        } else {
          ok = false;
        }
      } catch (Throwable t) {
        ok = false;
      } finally {
        downloading = false;
      }

      final boolean finalOk = ok;
      DrgVoiceProgress.dismiss();
      DrgPluginManager.H.post(() -> {
        if (cancelled[0]) return;
        if (finalOk) {
          Toast.makeText(ApplicationLoader.applicationContext, DrgLang.get("vai_ready"), Toast.LENGTH_LONG).show();
          if (onReady != null) onReady.run();
        } else {
          Toast.makeText(ApplicationLoader.applicationContext, DrgLang.get("vai_err"), Toast.LENGTH_LONG).show();
        }
      });
    }, "DrgVoiceAIDownload").start();
  }

  private static boolean downloadFile(
      String urlStr, File dst, long minBytes, long[] doneRef, long estTotal,
      boolean[] cancelled) {
    File part = new File(dst.getParentFile(), dst.getName() + ".part");
    HttpURLConnection conn = null;
    try {
      String curUrl = urlStr;
      for (int hop = 0; hop < 8; hop++) {
        conn = (HttpURLConnection) new URL(curUrl).openConnection();
        conn.setConnectTimeout(20000);
        conn.setReadTimeout(45000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("User-Agent", "DrgGram-Android");
        int code = conn.getResponseCode();
        if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
          String loc = conn.getHeaderField("Location");
          conn.disconnect();
          if (loc == null || loc.isEmpty()) return false;
          curUrl = loc;
          continue;
        }
        if (code != 200) return false;
        break;
      }
      if (conn == null) return false;
      long contentLen = -1L;
      try {
        String cl = conn.getHeaderField("Content-Length");
        if (cl != null && !cl.isEmpty()) contentLen = Long.parseLong(cl.trim());
      } catch (Throwable ignored) {}
      if (contentLen > 0) {
        estTotal = Math.max(estTotal, doneRef[0] + contentLen);
      }
      final long totalFinal = estTotal;
      long lastUiMs = 0L;
      try (InputStream is = new BufferedInputStream(conn.getInputStream(), 65536);
           BufferedOutputStream os = new BufferedOutputStream(new FileOutputStream(part), 65536)) {
        byte[] buf = new byte[32768];
        int n;
        while ((n = is.read(buf)) > 0) {
          if (cancelled[0]) {
            part.delete();
            return false;
          }
          os.write(buf, 0, n);
          doneRef[0] += n;
          long now = SystemClock.uptimeMillis();
          if (now - lastUiMs >= 100L) {
            lastUiMs = now;
            final long d = doneRef[0];
            final int pct = (int) Math.min(99L, (d * 100L) / Math.max(1L, totalFinal));
            DrgVoiceProgress.update(pct, String.format("%.1f / %.1f MB", d / 1048576f, totalFinal / 1048576f));
          }
        }
        os.flush();
      }
      if (part.length() < minBytes) {
        part.delete();
        return false;
      }
      if (dst.exists()) dst.delete();
      return part.renameTo(dst);
    } catch (Throwable t) {
      part.delete();
      return false;
    } finally {
      if (conn != null) conn.disconnect();
    }
  }

  // ===== RAW PCM CAPTURE DURING VOICE MESSAGE RECORDING =====

  public static boolean shouldCaptureCleanPcm() {
    return capturing && DrgPluginManager.getVoiceMode(UserConfig.selectedAccount) > 0;
  }

  public static void beginRoundVideoCapture() {
    roundVideoCapturing = DrgPluginManager.getVoiceMode(UserConfig.selectedAccount) > 0;
  }

  public static void endRoundVideoCapture() {
    roundVideoCapturing = false;
  }

  public static boolean isRoundVideoRawMode() {
    return roundVideoCapturing && DrgPluginManager.getVoiceMode(UserConfig.selectedAccount) > 0;
  }

  public static boolean shouldProcessVideoNote(int account) {
    return DrgPluginManager.getVoiceMode(account) > 0;
  }

  public static boolean shouldProcessVoiceMessage(int account) {
    return DrgPluginManager.getVoiceMode(account) > 0;
  }

  // Hybrid 3-tier AI voice conversion:
  // 1) Free Cloud GPU Seed-VC v2 (10/10 indistinguishable real human voice when online)
  // 2) Local Offline 22.05 kHz Studio OpenVoice V2 (when offline or ZeroGPU cooldown)
  // 3) Local Built-in DrgVoice DSP (zero-download offline safety net)
  private static DrgRvcEngine.ConvertedAudio convertHybrid(
      short[] inPcm, int inSr, int mode, java.util.concurrent.atomic.AtomicBoolean cancelFlag, boolean[] fromCloudOut) throws Exception {
    if (fromCloudOut != null && fromCloudOut.length > 0) fromCloudOut[0] = false;

    // Tier 1: Online Cloud GPU (Seed-VC v2 -> MeanVC2)
    DrgRvcEngine.ConvertedAudio cloud = DrgVoiceCloud.convert(inPcm, inSr, mode, cancelFlag);
    if (cancelFlag != null && cancelFlag.get()) return null;
    if (cloud != null && cloud.samples != null && cloud.samples.length >= 1000) {
      if (fromCloudOut != null && fromCloudOut.length > 0) fromCloudOut[0] = true;
      return cloud;
    }

    // Tier 2: Offline 22.05 kHz Studio OpenVoice V2 (if installed)
    if (DrgRvcEngine.isInstalled()) {
      DrgRvcEngine.ConvertedAudio local = DrgRvcEngine.convert(inPcm, inSr, mode, cancelFlag);
      if (cancelFlag != null && cancelFlag.get()) return null;
      if (local != null && local.samples != null && local.samples.length >= 1000) {
        return local;
      }
    }

    // Tier 3: Zero-download built-in DSP fallback (when completely offline & pack not downloaded)
    short[] dspCopy = Arrays.copyOf(inPcm, inPcm.length);
    int dspSr = inSr > 0 ? inSr : 48000;
    for (int off = 0; off < dspCopy.length; off += 2048) {
      int n = Math.min(2048, dspCopy.length - off);
      DrgVoice.processShortsPcm(dspCopy, off, n, dspSr, mode);
    }
    float[] f = new float[dspCopy.length];
    for (int i = 0; i < dspCopy.length; i++) f[i] = dspCopy[i] / 32768.0f;
    return new DrgRvcEngine.ConvertedAudio(f, dspSr);
  }

  // ===== MP4 VIDEO NOTE (ROUND VIDEO) AI VOICE CONVERSION (ZERO VIDEO RE-ENCODE!) =====

  public static File processMp4VideoNoteIfNeeded(int account, File mp4File) {
    final int mode = DrgPluginManager.getVoiceMode(account);
    if (mp4File == null || !mp4File.exists() || mode <= 0) {
      return mp4File;
    }
    final java.util.concurrent.atomic.AtomicBoolean cancelFlag = new java.util.concurrent.atomic.AtomicBoolean(false);
    cancelCurrentRun = false;
    boolean completedOk = false;
    DrgVoiceProgress.show(ApplicationLoader.applicationContext, DrgLang.get("vai_processing"), DrgLang.get("vai_stage_prep"), () -> {
      cancelCurrentRun = true;
      cancelFlag.set(true);
    });
    DrgVoiceProgress.update(4, 14, DrgLang.get("vai_stage_prep"));

    MediaExtractor vExt = null;
    MediaExtractor aExt = null;
    MediaMuxer muxer = null;
    File outMp4 = new File(mp4File.getParentFile(), mp4File.getName() + ".ai.mp4");
    try {
      // 1. Decode audio track from MP4 into mono 16-bit PCM
      aExt = new MediaExtractor();
      aExt.setDataSource(mp4File.getAbsolutePath());
      int audioTrackIdx = -1;
      MediaFormat inAudioFmt = null;
      for (int i = 0; i < aExt.getTrackCount(); i++) {
        MediaFormat f = aExt.getTrackFormat(i);
        String mime = f.getString(MediaFormat.KEY_MIME);
        if (mime != null && mime.startsWith("audio/")) {
          audioTrackIdx = i;
          inAudioFmt = f;
          break;
        }
      }
      if (audioTrackIdx < 0 || inAudioFmt == null) {
        return mp4File;
      }
      aExt.selectTrack(audioTrackIdx);
      int inSr = inAudioFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE) ? inAudioFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) : 48000;
      int inCh = inAudioFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT) ? inAudioFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 1;
      short[] rawMono = decodeAudioTrackToMonoPcm(aExt, inAudioFmt, inCh);
      if (rawMono == null || rawMono.length < (int) (inSr * 0.5f)) {
        return mp4File;
      }

      // 2. Run Hybrid AI conversion (Seed-VC HD GPU online -> OpenVoice V2 offline -> DSP fallback)
      boolean[] fromCloud = {false};
      DrgRvcEngine.ConvertedAudio conv = convertHybrid(rawMono, inSr, mode, cancelFlag, fromCloud);
      if (cancelCurrentRun || conv == null || conv.samples == null || conv.samples.length < 1000) {
        return mp4File;
      }
      normalizeSoftLimit(conv.samples);
      if (!fromCloud[0] || !DrgVoiceCloud.isPureNaturalCloudMode(mode)) {
        applyRolePostPolish(conv.samples, conv.sampleRate, mode);
        normalizeSoftLimit(conv.samples);
      }
      DrgVoiceProgress.update(92, 99, DrgLang.get("vai_stage_enc"));
      short[] aiMono = resampleFloatToShort(conv.samples, conv.sampleRate, inSr);
      if (aiMono == null || aiMono.length == 0) {
        return mp4File;
      }

      // 3. Remux original video track (copy stream, zero loss!) + newly AAC-encoded AI audio track
      vExt = new MediaExtractor();
      vExt.setDataSource(mp4File.getAbsolutePath());
      int videoTrackIdx = -1;
      MediaFormat inVideoFmt = null;
      for (int i = 0; i < vExt.getTrackCount(); i++) {
        MediaFormat f = vExt.getTrackFormat(i);
        String mime = f.getString(MediaFormat.KEY_MIME);
        if (mime != null && mime.startsWith("video/")) {
          videoTrackIdx = i;
          inVideoFmt = f;
          break;
        }
      }
      if (videoTrackIdx < 0 || inVideoFmt == null) {
        return mp4File;
      }
      vExt.selectTrack(videoTrackIdx);

      if (outMp4.exists()) outMp4.delete();
      muxer = new MediaMuxer(outMp4.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
      if (inVideoFmt.containsKey(MediaFormat.KEY_ROTATION)) {
        try { muxer.setOrientationHint(inVideoFmt.getInteger(MediaFormat.KEY_ROTATION)); } catch (Throwable ignored) {}
      }
      int muxVideoTrack = muxer.addTrack(inVideoFmt);

      MediaFormat aacFmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, inSr, 1);
      aacFmt.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
      aacFmt.setInteger(MediaFormat.KEY_BIT_RATE, 96000);
      aacFmt.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384);

      MediaCodec enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
      enc.configure(aacFmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
      enc.start();

      // Encode AI PCM -> collect AAC frames + wait for real output format with CSD-0
      ByteArrayOutputStream aacData = new ByteArrayOutputStream();
      java.util.ArrayList<long[]> aacMeta = new java.util.ArrayList<>(); // [offset, size, ptsUs, flags]
      MediaFormat actualAacFmt = encodeMonoPcmToAac(enc, aiMono, inSr, aacData, aacMeta);
      try { enc.stop(); } catch (Throwable ignored) {}
      try { enc.release(); } catch (Throwable ignored) {}

      if (actualAacFmt == null || aacMeta.isEmpty()) {
        outMp4.delete();
        return mp4File;
      }

      int muxAudioTrack = muxer.addTrack(actualAacFmt);
      muxer.start();

      // Copy video samples verbatim
      ByteBuffer vBuf = ByteBuffer.allocateDirect(512 * 1024);
      MediaCodec.BufferInfo vInfo = new MediaCodec.BufferInfo();
      while (true) {
        vBuf.clear();
        int sz = vExt.readSampleData(vBuf, 0);
        if (sz < 0) break;
        vInfo.offset = 0;
        vInfo.size = sz;
        vInfo.presentationTimeUs = vExt.getSampleTime();
        int sf = vExt.getSampleFlags();
        vInfo.flags = ((sf & MediaExtractor.SAMPLE_FLAG_SYNC) != 0) ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
        muxer.writeSampleData(muxVideoTrack, vBuf, vInfo);
        vExt.advance();
      }

      // Write AI AAC samples
      byte[] allAac = aacData.toByteArray();
      ByteBuffer aBuf = ByteBuffer.wrap(allAac);
      MediaCodec.BufferInfo aInfo = new MediaCodec.BufferInfo();
      for (long[] m : aacMeta) {
        aInfo.offset = (int) m[0];
        aInfo.size = (int) m[1];
        aInfo.presentationTimeUs = m[2];
        aInfo.flags = (int) m[3];
        muxer.writeSampleData(muxAudioTrack, aBuf, aInfo);
      }

      muxer.stop();
      muxer.release();
      muxer = null;

      if (outMp4.exists() && outMp4.length() > 1000) {
        completedOk = true;
        DrgVoiceProgress.completeAndDismiss();
        if (mp4File.exists()) mp4File.delete();
        if (outMp4.renameTo(mp4File)) {
          return mp4File;
        }
        return outMp4;
      }
      outMp4.delete();
    } catch (Throwable ignored) {
      try { if (outMp4.exists()) outMp4.delete(); } catch (Throwable ignored2) {}
    } finally {
      if (!completedOk) DrgVoiceProgress.dismiss();
      try { if (muxer != null) muxer.release(); } catch (Throwable ignored) {}
      try { if (vExt != null) vExt.release(); } catch (Throwable ignored) {}
      try { if (aExt != null) aExt.release(); } catch (Throwable ignored) {}
    }
    return mp4File;
  }

  private static short[] decodeAudioTrackToMonoPcm(MediaExtractor ext, MediaFormat fmt, int chCount) {
    MediaCodec dec = null;
    try {
      String mime = fmt.getString(MediaFormat.KEY_MIME);
      if (mime == null) return null;
      dec = MediaCodec.createDecoderByType(mime);
      dec.configure(fmt, null, null, 0);
      dec.start();

      ByteArrayOutputStream pcmOut = new ByteArrayOutputStream(65536);
      MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
      boolean inDone = false, outDone = false;
      int ch = Math.max(1, chCount);
      int maxBytes = 48000 * 600 * 2; // cap 10 min mono

      while (!outDone && pcmOut.size() < maxBytes) {
        if (!inDone) {
          int inIdx = dec.dequeueInputBuffer(10000);
          if (inIdx >= 0) {
            ByteBuffer inBuf = dec.getInputBuffer(inIdx);
            if (inBuf != null) {
              inBuf.clear();
              int sz = ext.readSampleData(inBuf, 0);
              if (sz < 0) {
                dec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                inDone = true;
              } else {
                dec.queueInputBuffer(inIdx, 0, sz, ext.getSampleTime(), 0);
                ext.advance();
              }
            }
          }
        }
        int outIdx = dec.dequeueOutputBuffer(info, 10000);
        if (outIdx >= 0) {
          ByteBuffer outBuf = dec.getOutputBuffer(outIdx);
          if (outBuf != null && info.size > 0) {
            outBuf.position(info.offset);
            outBuf.limit(info.offset + info.size);
            outBuf.order(ByteOrder.LITTLE_ENDIAN);
            int totalShorts = info.size / 2;
            int frames = totalShorts / ch;
            byte[] monoBytes = new byte[frames * 2];
            for (int f = 0; f < frames; f++) {
              int sum = 0;
              for (int c = 0; c < ch; c++) {
                sum += outBuf.getShort();
              }
              short avg = (short) (sum / ch);
              monoBytes[f * 2] = (byte) (avg & 0xFF);
              monoBytes[f * 2 + 1] = (byte) ((avg >> 8) & 0xFF);
            }
            pcmOut.write(monoBytes);
          }
          dec.releaseOutputBuffer(outIdx, false);
          if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
            outDone = true;
          }
        } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
          MediaFormat nf = dec.getOutputFormat();
          if (nf.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
            ch = Math.max(1, nf.getInteger(MediaFormat.KEY_CHANNEL_COUNT));
          }
        }
      }

      byte[] raw = pcmOut.toByteArray();
      int cnt = raw.length / 2;
      if (cnt <= 0) return null;
      short[] out = new short[cnt];
      ByteBuffer.wrap(raw, 0, cnt * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(out);
      return out;
    } catch (Throwable ignored) {
      return null;
    } finally {
      if (dec != null) {
        try { dec.stop(); } catch (Throwable ignored) {}
        try { dec.release(); } catch (Throwable ignored) {}
      }
    }
  }

  private static MediaFormat encodeMonoPcmToAac(
      MediaCodec enc, short[] pcm, int sr,
      ByteArrayOutputStream aacData, java.util.ArrayList<long[]> aacMeta) {
    MediaFormat outFmt = null;
    MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
    int pos = 0;
    boolean inDone = false, outDone = false;
    while (!outDone) {
      if (!inDone) {
        int inIdx = enc.dequeueInputBuffer(10000);
        if (inIdx >= 0) {
          ByteBuffer inBuf = enc.getInputBuffer(inIdx);
          if (inBuf != null) {
            inBuf.clear();
            inBuf.order(ByteOrder.LITTLE_ENDIAN);
            int maxSamples = inBuf.capacity() / 2;
            if (pos >= pcm.length) {
              enc.queueInputBuffer(inIdx, 0, 0, (pos * 1_000_000L) / sr, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
              inDone = true;
            } else {
              int n = Math.min(maxSamples, pcm.length - pos);
              for (int i = 0; i < n; i++) inBuf.putShort(pcm[pos + i]);
              long ptsUs = (pos * 1_000_000L) / sr;
              enc.queueInputBuffer(inIdx, 0, n * 2, ptsUs, 0);
              pos += n;
            }
          }
        }
      }
      int outIdx = enc.dequeueOutputBuffer(info, 10000);
      if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
        outFmt = enc.getOutputFormat();
      } else if (outIdx >= 0) {
        ByteBuffer outBuf = enc.getOutputBuffer(outIdx);
        if (outBuf != null && info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
          outBuf.position(info.offset);
          outBuf.limit(info.offset + info.size);
          byte[] chunk = new byte[info.size];
          outBuf.get(chunk);
          long off = aacData.size();
          aacData.write(chunk, 0, chunk.length);
          aacMeta.add(new long[]{off, chunk.length, info.presentationTimeUs, info.flags});
        }
        enc.releaseOutputBuffer(outIdx, false);
        if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
          outDone = true;
        }
      }
    }
    return outFmt;
  }

  public static void beginCapture(boolean isResume) {
    synchronized (CAP_LOCK) {
      if (DrgPluginManager.getVoiceMode(UserConfig.selectedAccount) <= 0) {
        capturing = false;
        return;
      }
      try {
        if (!isResume) {
          closeCaptureLocked(true);
          File dir = new File(ApplicationLoader.applicationContext.getCacheDir(), DIR_NAME);
          if (!dir.exists()) dir.mkdirs();
          captureFile = new File(dir, "rec_raw.pcm");
          captureFos = new FileOutputStream(captureFile, false);
          captureSamples = 0;
        } else if (captureFile != null && captureFos == null) {
          captureFos = new FileOutputStream(captureFile, true);
        }
        capturing = true;
      } catch (Throwable ignored) {
        capturing = false;
      }
    }
  }

  public static void cancelCapture() {
    synchronized (CAP_LOCK) {
      capturing = false;
      closeCaptureLocked(true);
    }
  }

  private static void closeCaptureLocked(boolean deleteFile) {
    if (captureFos != null) {
      try { captureFos.flush(); } catch (Throwable ignored) {}
      try { captureFos.close(); } catch (Throwable ignored) {}
      captureFos = null;
    }
    if (deleteFile && captureFile != null) {
      try { captureFile.delete(); } catch (Throwable ignored) {}
      captureFile = null;
      captureSamples = 0;
    }
  }

  public static void appendPcmByteBuffer(ByteBuffer buf, int len, int sr) {
    if (!capturing || buf == null || len < 2) return;
    synchronized (CAP_LOCK) {
      if (!capturing || captureFos == null || captureSamples >= MAX_CAPTURE_SAMPLES) return;
      try {
        captureSr = sr > 0 ? sr : 48000;
        byte[] tmp = new byte[len];
        int oldPos = buf.position();
        buf.position(0);
        buf.get(tmp, 0, len);
        buf.position(oldPos);
        captureFos.write(tmp);
        captureSamples += len / 2;
      } catch (Throwable ignored) {}
    }
  }

  public static void appendPcmShorts(short[] s, int off, int len, int sr) {
    if (!capturing || s == null || len <= 0) return;
    synchronized (CAP_LOCK) {
      if (!capturing || captureFos == null || captureSamples >= MAX_CAPTURE_SAMPLES) return;
      try {
        captureSr = sr > 0 ? sr : 48000;
        byte[] tmp = new byte[len * 2];
        for (int i = 0; i < len; i++) {
          short v = s[off + i];
          tmp[i * 2] = (byte) (v & 0xFF);
          tmp[i * 2 + 1] = (byte) ((v >> 8) & 0xFF);
        }
        captureFos.write(tmp);
        captureSamples += len;
      } catch (Throwable ignored) {}
    }
  }

  public static void appendPcmBytes(byte[] b, int off, int len, int sr) {
    if (!capturing || b == null || len < 2) return;
    synchronized (CAP_LOCK) {
      if (!capturing || captureFos == null || captureSamples >= MAX_CAPTURE_SAMPLES) return;
      try {
        captureSr = sr > 0 ? sr : 48000;
        captureFos.write(b, off, len);
        captureSamples += len / 2;
      } catch (Throwable ignored) {}
    }
  }

  // ===== POST-RECORDING AI VOICE CONVERSION HOOK (called on MediaController.fileEncodingQueue) =====

  public static File processAfterJoin(int account, File joinedOgg, MediaController mc, int encodeSr) {
    final int mode = DrgPluginManager.getVoiceMode(account);
    File rawFile;
    int inSr;
    synchronized (CAP_LOCK) {
      capturing = false;
      rawFile = captureFile;
      inSr = captureSr > 0 ? captureSr : (encodeSr > 0 ? encodeSr : 48000);
      closeCaptureLocked(false);
    }
    if (joinedOgg == null || mode <= 0 || rawFile == null || !rawFile.exists()) {
      if (rawFile != null) rawFile.delete();
      return joinedOgg;
    }
    long rawBytes = rawFile.length();
    int totalSamples = (int) (rawBytes / 2);
    // Require at least 0.4s of audio
    if (totalSamples < (int) (inSr * 0.4f)) {
      FileLog.d("DrgVoiceAI: capture too short (" + totalSamples + " samples @ " + inSr + ")");
      rawFile.delete();
      return joinedOgg;
    }

    final java.util.concurrent.atomic.AtomicBoolean cancelFlag = new java.util.concurrent.atomic.AtomicBoolean(false);
    cancelCurrentRun = false;
    boolean completedOk = false;
    final String vTitle = DrgLang.get("vai_processing");
    DrgVoiceProgress.show(ApplicationLoader.applicationContext, vTitle, DrgLang.get("vai_stage_prep"), () -> {
      cancelCurrentRun = true;
      cancelFlag.set(true);
    });
    DrgVoiceProgress.update(4, 14, DrgLang.get("vai_stage_prep"));

    try {
      short[] inPcm = readPcmFile(rawFile, totalSamples);
      rawFile.delete();
      if (inPcm == null || inPcm.length == 0 || cancelCurrentRun) {
        return joinedOgg;
      }

      boolean[] fromCloud = {false};
      DrgRvcEngine.ConvertedAudio conv = convertHybrid(inPcm, inSr, mode, cancelFlag, fromCloud);
      if (cancelCurrentRun) return joinedOgg;
      if (conv == null || conv.samples == null || conv.samples.length < 1000) {
        FileLog.e("DrgVoiceAI: voice convert returned empty/short");
        DrgPluginManager.H.post(() -> {
          try { Toast.makeText(ApplicationLoader.applicationContext, "AI voice: empty output", Toast.LENGTH_SHORT).show(); } catch (Throwable ignored) {}
        });
        return joinedOgg;
      }

      normalizeSoftLimit(conv.samples);
      if (!fromCloud[0] || !DrgVoiceCloud.isPureNaturalCloudMode(mode)) {
        applyRolePostPolish(conv.samples, conv.sampleRate, mode);
        normalizeSoftLimit(conv.samples);
      }

      DrgVoiceProgress.update(92, 99, DrgLang.get("vai_stage_enc"));
      int outSr = encodeSr > 0 ? encodeSr : 48000;
      short[] outPcm = resampleFloatToShort(conv.samples, conv.sampleRate, outSr);
      if (outPcm == null || outPcm.length == 0 || cancelCurrentRun) return joinedOgg;

      File tmpOgg = new File(joinedOgg.getParentFile(), joinedOgg.getName() + ".ai.ogg");
      if (tmpOgg.exists()) tmpOgg.delete();
      boolean encoded = mc.drgEncodePcmToOgg(outPcm, outSr, tmpOgg);
      if (encoded && tmpOgg.exists() && tmpOgg.length() > 100) {
        completedOk = true;
        DrgVoiceProgress.completeAndDismiss();
        if (joinedOgg.exists()) joinedOgg.delete();
        if (tmpOgg.renameTo(joinedOgg)) {
          return joinedOgg;
        }
        return tmpOgg;
      }
      FileLog.e("DrgVoiceAI: drgEncodePcmToOgg failed");
      DrgPluginManager.H.post(() -> {
        try { Toast.makeText(ApplicationLoader.applicationContext, "AI voice: encode failed", Toast.LENGTH_SHORT).show(); } catch (Throwable ignored) {}
      });
      tmpOgg.delete();
    } catch (Throwable t) {
      FileLog.e("DrgVoiceAI: processAfterJoin failed", t);
      String detail = t.getMessage();
      if (detail != null && detail.length() > 140) detail = detail.substring(0, 140);
      final String errMsg = "AI err: " + t.getClass().getSimpleName() + (detail != null ? (" - " + detail) : "");
      DrgPluginManager.H.post(() -> {
        try { Toast.makeText(ApplicationLoader.applicationContext, errMsg, Toast.LENGTH_LONG).show(); } catch (Throwable ignored) {}
      });
    } finally {
      if (!completedOk) DrgVoiceProgress.dismiss();
    }
    return joinedOgg;
  }

  private static short[] readPcmFile(File f, int maxSamples) {
    try (FileInputStream fis = new FileInputStream(f)) {
      byte[] raw = new byte[maxSamples * 2];
      int off = 0, n;
      while (off < raw.length && (n = fis.read(raw, off, raw.length - off)) > 0) {
        off += n;
      }
      int cnt = off / 2;
      short[] out = new short[cnt];
      ByteBuffer.wrap(raw, 0, cnt * 2).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(out);
      return out;
    } catch (Throwable ignored) {
      return null;
    }
  }

  // ===== OPENVOICE V2 ONNX INFERENCE =====

  private static void closeSessionsLocked() {
    if (encSession != null) {
      try { encSession.close(); } catch (Throwable ignored) {}
      encSession = null;
    }
    if (convSession != null) {
      try { convSession.close(); } catch (Throwable ignored) {}
      convSession = null;
    }
  }

  private static void ensureSessionsLocked() throws Exception {
    Context app = ApplicationLoader.applicationContext;
    File dir = modelDir(app);
    if (ortEnv == null) {
      ortEnv = OrtEnvironment.getEnvironment();
    }
    if (encSession == null || convSession == null) {
      OrtSession.SessionOptions opts = new OrtSession.SessionOptions();
      opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT);
      int threads = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 2));
      opts.setIntraOpNumThreads(threads);
      if (encSession == null) {
        encSession = ortEnv.createSession(new File(dir, ENC_FILE).getAbsolutePath(), opts);
      }
      if (convSession == null) {
        convSession = ortEnv.createSession(new File(dir, CONV_FILE).getAbsolutePath(), opts);
      }
    }
    lastOrtUseMs = SystemClock.uptimeMillis();
    DrgPluginManager.H.removeCallbacks(ortIdleCloser);
    DrgPluginManager.H.postDelayed(ortIdleCloser, 120_000L);
  }

  private static String findName(Set<String> names, String preferred, String fallbackSub) {
    if (names.contains(preferred)) return preferred;
    for (String n : names) {
      if (n.toLowerCase().contains(fallbackSub)) return n;
    }
    return names.iterator().next();
  }

  private static float[] convertAudioTo22k(short[] inPcm, int inSr, int mode) throws Exception {
    float[] audio22 = resampleShortToFloat(inPcm, inSr, MODEL_SR);
    if (audio22 == null || audio22.length < 1000) return null;

    float[] processed;
    if (usesFemaleAiEmbedding(mode)) {
      // Extract src embedding from the ORIGINAL clean voice BEFORE any pre-pitch!
      float[] srcRef = pickBestSegment(audio22, MODEL_SR * 4);
      float[][] srcRefSpec = computeLinearSpectrogramTimeFirst(srcRef);
      if (srcRefSpec.length < 4) return null;

      float preP = prePitchForMode(mode);
      float[] aiInput = (Math.abs(preP - 1.0f) > 0.02f) ? pitchShiftCubicWsola(audio22, preP, MODEL_SR) : audio22;
      // Higher tau (0.42-0.45) pulls the voice closer & more feminine to the user's reference speaker
      float tau = (mode == 1) ? 0.42f : ((mode == 2) ? 0.45f : 0.28f);

      float[] converted;
      synchronized (ORT_LOCK) {
        ensureSessionsLocked();
        float[] srcEmb = runToneExtract(srcRefSpec);
        if (srcEmb == null) return null;
        float[] tgtEmb = getTargetEmbeddingLocked(mode);
        if (tgtEmb == null) return null;
        converted = runToneConvertChunked(aiInput, srcEmb, tgtEmb, tau);
      }
      if (converted == null || converted.length == 0) return null;
      processed = converted;
    } else {
      // Male / Deep Male / Studio Radio / Walkie-Talkie / Demon / Robot / Tank:
      // NEVER overwrite chest formants with a bright/female MeloTTS base embedding!
      processed = Arrays.copyOf(audio22, audio22.length);
    }

    float pitch = postPitchForMode(mode);
    if (Math.abs(pitch - 1.0f) > 0.02f) {
      processed = pitchShiftCubicWsola(processed, pitch, MODEL_SR);
    }

    applyRolePostPolish(processed, MODEL_SR, mode);
    normalizeSoftLimit(processed);
    return processed;
  }

  // For modes 1 & 2, extract the REAL 256-d speaker embedding from the user-provided reference audio assets
  // (drg_voice_ref_1.m4a and drg_voice_ref_2.m4a) using tone_extract.onnx once, then cache on disk!
  private static float[] getTargetEmbeddingLocked(int mode) {
    if (mode == 1 || mode == 2) {
      File dir = modelDir(ApplicationLoader.applicationContext);
      File cacheFile = new File(dir, "ref_emb_v2_mode_" + mode + ".bin");
      if (cacheFile.exists() && cacheFile.length() == TONE_DIM * 4) {
        try (FileInputStream fis = new FileInputStream(cacheFile)) {
          byte[] raw = new byte[TONE_DIM * 4];
          int off = 0, n;
          while (off < raw.length && (n = fis.read(raw, off, raw.length - off)) > 0) off += n;
          if (off == raw.length) {
            ByteBuffer bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
            float[] cached = new float[TONE_DIM];
            for (int i = 0; i < TONE_DIM; i++) cached[i] = bb.getFloat();
            return cached;
          }
        } catch (Throwable ignored) {}
      }
      File tmpAsset = null;
      MediaExtractor ext = null;
      try {
        Context app = ApplicationLoader.applicationContext;
        File cDir = new File(app.getCacheDir(), DIR_NAME);
        if (!cDir.exists()) cDir.mkdirs();
        tmpAsset = new File(cDir, "tmp_ref_" + mode + ".m4a");
        try (InputStream is = app.getAssets().open("drg_voice_ref_" + mode + ".m4a");
             FileOutputStream os = new FileOutputStream(tmpAsset)) {
          byte[] buf = new byte[16384];
          int n;
          while ((n = is.read(buf)) > 0) os.write(buf, 0, n);
          os.flush();
        }
        ext = new MediaExtractor();
        ext.setDataSource(tmpAsset.getAbsolutePath());
        int aIdx = -1;
        MediaFormat fmt = null;
        for (int i = 0; i < ext.getTrackCount(); i++) {
          MediaFormat f = ext.getTrackFormat(i);
          String mime = f.getString(MediaFormat.KEY_MIME);
          if (mime != null && mime.startsWith("audio/")) { aIdx = i; fmt = f; break; }
        }
        if (aIdx >= 0 && fmt != null) {
          ext.selectTrack(aIdx);
          int sr = fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE) ? fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) : MODEL_SR;
          int ch = fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT) ? fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 1;
          short[] pcm = decodeAudioTrackToMonoPcm(ext, fmt, ch);
          if (pcm != null && pcm.length > 2000) {
            float[] f22 = resampleShortToFloat(pcm, sr, MODEL_SR);
            float[] seg = pickBestSegment(f22, MODEL_SR * 6);
            float[][] spec = computeLinearSpectrogramTimeFirst(seg);
            if (spec.length >= 4) {
              float[] emb = runToneExtract(spec);
              if (emb != null && emb.length == TONE_DIM) {
                try {
                  if (!dir.exists()) dir.mkdirs();
                  ByteBuffer bb = ByteBuffer.allocate(TONE_DIM * 4).order(ByteOrder.LITTLE_ENDIAN);
                  for (float v : emb) bb.putFloat(v);
                  try (FileOutputStream fos = new FileOutputStream(cacheFile)) {
                    fos.write(bb.array());
                  }
                } catch (Throwable ignored) {}
                FileLog.d("DrgVoiceAI: extracted & cached custom ref embedding for mode " + mode);
                return emb;
              }
            }
          }
        }
      } catch (Throwable t) {
        FileLog.e("DrgVoiceAI: failed to extract ref embedding for mode " + mode, t);
      } finally {
        try { if (ext != null) ext.release(); } catch (Throwable ignored) {}
        try { if (tmpAsset != null && tmpAsset.exists()) tmpAsset.delete(); } catch (Throwable ignored) {}
      }
    }
    return getTargetEmbedding(mode);
  }

  private static float[] runToneExtract(float[][] specTimeFirst) throws Exception {
    int frames = specTimeFirst.length;
    float[] flat = new float[frames * N_BINS];
    for (int t = 0; t < frames; t++) {
      System.arraycopy(specTimeFirst[t], 0, flat, t * N_BINS, N_BINS);
    }
    String inName = findName(encSession.getInputNames(), "input", "in");
    Map<String, OnnxTensor> inputs = new HashMap<>();
    try (OnnxTensor inTensor = OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(flat), new long[]{1, frames, N_BINS})) {
      inputs.put(inName, inTensor);
      try (OrtSession.Result res = encSession.run(inputs)) {
        Object val = res.get(0).getValue();
        return extractFlat256(val);
      }
    }
  }

  private static float[] extractFlat256(Object val) {
    float[] out = new float[TONE_DIM];
    if (val instanceof float[][]) {
      float[][] m = (float[][]) val;
      System.arraycopy(m[0], 0, out, 0, Math.min(TONE_DIM, m[0].length));
      return out;
    } else if (val instanceof float[][][]) {
      float[][][] m = (float[][][]) val;
      int n = Math.min(TONE_DIM, m[0].length);
      for (int i = 0; i < n; i++) out[i] = m[0][i][0];
      return out;
    } else if (val instanceof float[]) {
      float[] m = (float[]) val;
      System.arraycopy(m, 0, out, 0, Math.min(TONE_DIM, m.length));
      return out;
    }
    return null;
  }

  private static float[] runToneConvertChunked(float[] audio, float[] srcEmb, float[] tgtEmb, float tau) throws Exception {
    float totalSec = audio.length / (float) MODEL_SR;
    if (audio.length <= CHUNK_SAMPLES + OVERLAP_SAMPLES) {
      DrgVoiceProgress.update(25, String.format("0.0 / %.1f s", totalSec));
      float[] one = runToneConvertSingle(audio, srcEmb, tgtEmb, tau);
      DrgVoiceProgress.update(86, String.format("%.1f / %.1f s", totalSec, totalSec));
      return one;
    }
    float[] out = new float[audio.length];
    float[] weight = new float[audio.length];
    int step = CHUNK_SAMPLES - OVERLAP_SAMPLES;
    for (int start = 0; start < audio.length; start += step) {
      if (cancelCurrentRun) return null;
      int end = Math.min(audio.length, start + CHUNK_SAMPLES);
      int len = end - start;
      if (len < HOP * 4) break;
      int startPct = 15 + (int) ((start * 70L) / Math.max(1, audio.length));
      DrgVoiceProgress.update(startPct, String.format("%.1f / %.1f s", start / (float) MODEL_SR, totalSec));
      float[] chunk = Arrays.copyOfRange(audio, start, end);
      float[] conv = runToneConvertSingle(chunk, srcEmb, tgtEmb, tau);
      if (conv == null || conv.length == 0) continue;
      int copyLen = Math.min(len, conv.length);
      int fade = Math.min(OVERLAP_SAMPLES, copyLen / 4);
      for (int i = 0; i < copyLen; i++) {
        float w = 1.0f;
        if (start > 0 && i < fade) {
          w = (float) (0.5 - 0.5 * Math.cos(Math.PI * i / fade));
        } else if (end < audio.length && i >= copyLen - fade) {
          int rem = copyLen - 1 - i;
          w = (float) (0.5 - 0.5 * Math.cos(Math.PI * rem / fade));
        }
        out[start + i] += conv[i] * w;
        weight[start + i] += w;
      }
      int donePct = 15 + (int) ((end * 70L) / Math.max(1, audio.length));
      DrgVoiceProgress.update(Math.min(86, donePct), String.format("%.1f / %.1f s", end / (float) MODEL_SR, totalSec));
      if (end >= audio.length) break;
    }
    for (int i = 0; i < out.length; i++) {
      if (weight[i] > 1e-4f) out[i] /= weight[i];
    }
    return out;
  }

  private static float[] runToneConvertSingle(float[] audio, float[] srcEmb, float[] tgtEmb, float tau) throws Exception {
    float[] specFreqFirst = computeLinearSpectrogramFreqFirst(audio);
    int frames = specFreqFirst.length / N_BINS;
    if (frames < 4) return audio;

    Set<String> inNames = convSession.getInputNames();
    String nAudio = findName(inNames, "audio", "audio");
    String nLen = findName(inNames, "audio_length", "len");
    String nSrc = findName(inNames, "src_tone", "src");
    String nDst = findName(inNames, "dest_tone", "dest");
    if (!inNames.contains(nDst)) nDst = findName(inNames, "target", "tgt");
    String nTau = findName(inNames, "tau", "tau");

    Map<String, OnnxTensor> inputs = new HashMap<>();
    try (OnnxTensor tAudio = OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(specFreqFirst), new long[]{1, N_BINS, frames});
         OnnxTensor tLen = OnnxTensor.createTensor(ortEnv, LongBuffer.wrap(new long[]{frames}), new long[]{1});
         OnnxTensor tSrc = OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(srcEmb), new long[]{1, TONE_DIM, 1});
         OnnxTensor tDst = OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(tgtEmb), new long[]{1, TONE_DIM, 1});
         OnnxTensor tTau = OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(new float[]{tau}), new long[]{1})) {
      inputs.put(nAudio, tAudio);
      inputs.put(nLen, tLen);
      inputs.put(nSrc, tSrc);
      inputs.put(nDst, tDst);
      inputs.put(nTau, tTau);
      try (OrtSession.Result res = convSession.run(inputs)) {
        OnnxValue ov = res.get(0);
        Object val = ov.getValue();
        if (val instanceof float[][][]) {
          return ((float[][][]) val)[0][0];
        } else if (val instanceof float[][]) {
          return ((float[][]) val)[0];
        } else if (val instanceof float[]) {
          return (float[]) val;
        }
      }
    }
    return null;
  }

  // ===== DSP HELPERS (EXACT OPENVOICE V2 STFT, RADIX-2 FFT, CUBIC RESAMPLER & ROLE POLISH) =====

  private static float[] pickBestSegment(float[] audio, int maxLen) {
    if (audio.length <= maxLen) return audio;
    int step = MODEL_SR / 2;
    int bestStart = 0;
    double bestE = -1.0;
    for (int s = 0; s + maxLen <= audio.length; s += step) {
      double e = 0.0;
      for (int i = 0; i < maxLen; i += 8) {
        float v = audio[s + i];
        e += v * v;
      }
      if (e > bestE) {
        bestE = e;
        bestStart = s;
      }
    }
    return Arrays.copyOfRange(audio, bestStart, bestStart + maxLen);
  }

  private static float[] reflectPad(float[] x, int pad) {
    int n = x.length;
    float[] out = new float[n + 2 * pad];
    System.arraycopy(x, 0, out, pad, n);
    for (int i = 0; i < pad; i++) {
      int li = Math.min(n - 1, pad - i);
      int ri = Math.max(0, n - 2 - i);
      out[i] = x[li];
      out[pad + n + i] = x[ri];
    }
    return out;
  }

  private static float[][] computeLinearSpectrogramTimeFirst(float[] audio) {
    float[] padded = reflectPad(audio, REFLECT_PAD);
    int frames = Math.max(1, (padded.length - N_FFT) / HOP + 1);
    float[][] spec = new float[frames][N_BINS];
    float[] re = new float[N_FFT];
    float[] im = new float[N_FFT];
    for (int t = 0; t < frames; t++) {
      int off = t * HOP;
      for (int i = 0; i < N_FFT; i++) {
        re[i] = padded[off + i] * HANN[i];
        im[i] = 0f;
      }
      fft1024(re, im);
      for (int k = 0; k < N_BINS; k++) {
        spec[t][k] = (float) Math.sqrt(re[k] * re[k] + im[k] * im[k] + 1e-6);
      }
    }
    return spec;
  }

  private static float[] computeLinearSpectrogramFreqFirst(float[] audio) {
    float[] padded = reflectPad(audio, REFLECT_PAD);
    int frames = Math.max(1, (padded.length - N_FFT) / HOP + 1);
    float[] spec = new float[N_BINS * frames];
    float[] re = new float[N_FFT];
    float[] im = new float[N_FFT];
    for (int t = 0; t < frames; t++) {
      int off = t * HOP;
      for (int i = 0; i < N_FFT; i++) {
        re[i] = padded[off + i] * HANN[i];
        im[i] = 0f;
      }
      fft1024(re, im);
      for (int k = 0; k < N_BINS; k++) {
        spec[k * frames + t] = (float) Math.sqrt(re[k] * re[k] + im[k] * im[k] + 1e-6);
      }
    }
    return spec;
  }

  // Fast in-place iterative Cooley-Tukey Radix-2 FFT for N = 1024
  private static void fft1024(float[] re, float[] im) {
    int n = 1024;
    int j = 0;
    for (int i = 1; i < n; i++) {
      int bit = n >> 1;
      for (; (j & bit) != 0; bit >>= 1) j ^= bit;
      j ^= bit;
      if (i < j) {
        float tr = re[i]; re[i] = re[j]; re[j] = tr;
        float ti = im[i]; im[i] = im[j]; im[j] = ti;
      }
    }
    for (int len = 2; len <= n; len <<= 1) {
      double ang = -2.0 * Math.PI / len;
      float wLenR = (float) Math.cos(ang);
      float wLenI = (float) Math.sin(ang);
      int half = len >> 1;
      for (int i = 0; i < n; i += len) {
        float wR = 1f, wI = 0f;
        for (int k = 0; k < half; k++) {
          int u = i + k, v = u + half;
          float tR = re[v] * wR - im[v] * wI;
          float tI = re[v] * wI + im[v] * wR;
          re[v] = re[u] - tR;
          im[v] = im[u] - tI;
          re[u] += tR;
          im[u] += tI;
          float nwR = wR * wLenR - wI * wLenI;
          wI = wR * wLenI + wI * wLenR;
          wR = nwR;
        }
      }
    }
  }

  private static float cubicAt(float[] x, double pos) {
    int n = x.length;
    int i1 = (int) Math.floor(pos);
    float t = (float) (pos - i1);
    float p0 = x[Math.max(0, Math.min(n - 1, i1 - 1))];
    float p1 = x[Math.max(0, Math.min(n - 1, i1))];
    float p2 = x[Math.max(0, Math.min(n - 1, i1 + 1))];
    float p3 = x[Math.max(0, Math.min(n - 1, i1 + 2))];
    float a = -0.5f * p0 + 1.5f * p1 - 1.5f * p2 + 0.5f * p3;
    float b = p0 - 2.5f * p1 + 2.0f * p2 - 0.5f * p3;
    float c = -0.5f * p0 + 0.5f * p2;
    return ((a * t + b) * t + c) * t + p1;
  }

  private static float[] resampleShortToFloat(short[] in, int inSr, int outSr) {
    if (inSr == outSr) {
      float[] o = new float[in.length];
      for (int i = 0; i < in.length; i++) o[i] = in[i] / 32768.0f;
      return o;
    }
    float[] f = new float[in.length];
    for (int i = 0; i < in.length; i++) f[i] = in[i] / 32768.0f;
    // Simple 3-tap lowpass when downsampling to reduce aliasing
    if (inSr > outSr) {
      float[] lp = new float[f.length];
      for (int i = 1; i < f.length - 1; i++) {
        lp[i] = 0.25f * f[i - 1] + 0.5f * f[i] + 0.25f * f[i + 1];
      }
      if (f.length > 0) { lp[0] = f[0]; lp[f.length - 1] = f[f.length - 1]; }
      f = lp;
    }
    int outLen = Math.max(1, (int) Math.round((double) in.length * outSr / inSr));
    float[] out = new float[outLen];
    double ratio = (double) inSr / outSr;
    for (int i = 0; i < outLen; i++) {
      out[i] = cubicAt(f, i * ratio);
    }
    return out;
  }

  private static short[] resampleFloatToShort(float[] in, int inSr, int outSr) {
    int outLen = Math.max(1, (int) Math.round((double) in.length * outSr / inSr));
    short[] out = new short[outLen];
    double ratio = (double) inSr / outSr;
    for (int i = 0; i < outLen; i++) {
      float v = (inSr == outSr) ? in[i] : cubicAt(in, i * ratio);
      int s = Math.round(v * 32767.0f);
      out[i] = (short) Math.max(-32768, Math.min(32767, s));
    }
    return out;
  }

  // Clean Hann-windowed Cubic WSOLA pitch shift (used ONLY before AI tone resynthesis!)
  private static float[] pitchShiftCubicWsola(float[] in, float pitch, int sr) {
    int n = in.length;
    int hop = Math.max(256, (int) (sr * 0.016f)); // 16ms hop -> guaranteed even win = 2*hop
    int win = hop * 2;
    if (n <= win + 8) return in;
    int search = hop / 2;
    float[] hw = new float[win];
    for (int i = 0; i < win; i++) hw[i] = (float) (0.5 - 0.5 * Math.cos(2.0 * Math.PI * i / win));
    float[] out = new float[n];
    float[] norm = new float[n];
    float[] prev = new float[hop];
    boolean hasPrev = false;

    for (int pos = 0; pos + win < n; pos += hop) {
      int best = pos;
      if (hasPrev) {
        double bestSc = -1e18;
        int minD = Math.max(-search, -pos);
        int maxD = Math.min(search, n - 1 - pos - (int) Math.ceil(win * pitch));
        for (int d = minD; d <= maxD; d += 3) {
          double num = 0.0, den = 1e-9;
          for (int k = 0; k < hop; k += 4) {
            float a = prev[k];
            float b = cubicAt(in, pos + d + k * pitch);
            num += a * b;
            den += b * b;
          }
          double sc = num / Math.sqrt(den);
          if (sc > bestSc) { bestSc = sc; best = pos + d; }
        }
      }
      for (int k = 0; k < win; k++) {
        float s = cubicAt(in, best + k * pitch);
        if (k >= hop) prev[k - hop] = s;
        float w = hw[k];
        out[pos + k] += s * w;
        norm[pos + k] += w;
      }
      hasPrev = true;
    }
    for (int i = 0; i < n; i++) {
      out[i] = norm[i] > 1e-4f ? (out[i] / norm[i]) : in[i];
    }
    return out;
  }

  // Lightweight studio biquad filter for authentic EQ / radio / tank / announcer shaping
  private static final class SimpleBq {
    double b0=1,b1=0,b2=0,a1=0,a2=0,x1=0,x2=0,y1=0,y2=0;
    void setHPF(double fs,double fc,double q){double w0=2*Math.PI*Math.min(fc,fs*0.42)/fs,cs=Math.cos(w0),al=Math.sin(w0)/(2*q),a0=1+al;b0=((1+cs)/2)/a0;b1=(-(1+cs))/a0;b2=b0;a1=(-2*cs)/a0;a2=(1-al)/a0;}
    void setLPF(double fs,double fc,double q){double w0=2*Math.PI*Math.min(fc,fs*0.45)/fs,cs=Math.cos(w0),al=Math.sin(w0)/(2*q),a0=1+al;b0=((1-cs)/2)/a0;b1=(1-cs)/a0;b2=b0;a1=(-2*cs)/a0;a2=(1-al)/a0;}
    void setPeak(double fs,double fc,double q,double db){double A=Math.pow(10,db/40),w0=2*Math.PI*Math.min(fc,fs*0.44)/fs,cs=Math.cos(w0),al=Math.sin(w0)/(2*q),a0=1+al/A;b0=(1+al*A)/a0;b1=(-2*cs)/a0;b2=(1-al*A)/a0;a1=b1;a2=(1-al/A)/a0;}
    void setHighShelf(double fs,double fc,double db){double A=Math.pow(10,db/40),w0=2*Math.PI*Math.min(fc,fs*0.44)/fs,cs=Math.cos(w0),sn=Math.sin(w0),bt=2*Math.sqrt(A)*sn/Math.sqrt(2),a0=(A+1)-(A-1)*cs+bt;b0=(A*((A+1)+(A-1)*cs+bt))/a0;b1=(-2*A*((A-1)+(A+1)*cs))/a0;b2=(A*((A+1)+(A-1)*cs-bt))/a0;a1=(2*((A-1)-(A+1)*cs))/a0;a2=((A+1)-(A-1)*cs-bt)/a0;}
    void apply(float[] y){for(int i=0;i<y.length;i++){double x=y[i];double v=b0*x+b1*x1+b2*x2-a1*y1-a2*y2;x2=x1;x1=x;y2=y1;y1=v;y[i]=(float)v;}}
  }

  // Verified studio EQ, dynamics, and FX tuned for 22.05 kHz OpenVoice V2 across all 12 voices
  private static void applyRolePostPolish(float[] y, int sr, int mode) {
    SimpleBq b1 = new SimpleBq(), b2 = new SimpleBq(), b3 = new SimpleBq(), b4 = new SimpleBq();
    if (mode == 1) { // Soft Female (22.05 kHz OpenVoice V2 - silky clean natural voice)
      b1.setHPF(sr, 75, 0.70); b1.apply(y);
    } else if (mode == 2) { // Velvet Female (warm velvet adult woman)
      b1.setHPF(sr, 68, 0.70); b1.apply(y);
      b2.setPeak(sr, 230, 0.90, 1.5); b2.apply(y);
    } else if (mode == 3) { // Soft Male (warm calm young male)
      b1.setHPF(sr, 70, 0.70); b1.apply(y);
      b2.setPeak(sr, 175, 1.0, 1.8); b2.apply(y);
    } else if (mode == 4) { // Deep Male (clean resonant studio baritone)
      b1.setHPF(sr, 52, 0.70); b1.apply(y);
      b2.setPeak(sr, 110, 0.85, 3.8); b2.apply(y);
      b3.setLPF(sr, 6800, 0.72); b3.apply(y);
    } else if (mode == 5) { // Robotic (crisp vocoder + metallic comb resonator)
      b1.setHPF(sr, 220, 0.85); b1.apply(y);
      b2.setLPF(sr, 3800, 0.85); b2.apply(y);
      int comb = Math.max(64, (int) (sr * 0.011f));
      float[] copy = Arrays.copyOf(y, y.length);
      double p1 = 0, p2 = 0;
      for (int i = 0; i < y.length; i++) {
        p1 += 2 * Math.PI * 56.0 / sr;
        p2 += 2 * Math.PI * 112.0 / sr;
        float s = copy[i];
        if (i >= comb) s = s * 0.72f + copy[i - comb] * 0.42f;
        y[i] = s * (float) (0.62 + 0.42 * Math.sin(p1) + 0.16 * Math.cos(p2));
      }
    } else if (mode == 6) { // Child (authentic studio child)
      b1.setHPF(sr, 120, 0.70); b1.apply(y);
    } else if (mode == 7) { // Studio Radio (deep FM broadcast proximity + presence)
      b1.setHPF(sr, 58, 0.75); b1.apply(y);
      b2.setPeak(sr, 105, 0.85, 5.5); b2.apply(y);
      b3.setPeak(sr, 450, 1.1, -2.5); b3.apply(y);
      b4.setPeak(sr, 3800, 1.0, 3.2); b4.apply(y);
      for (int i = 0; i < y.length; i++) {
        y[i] = (float) Math.tanh(y[i] * 1.75f) * 0.90f;
      }
    } else if (mode == 8) { // Mickey Mouse (cheerful playful cartoon)
      b1.setHPF(sr, 160, 0.72); b1.apply(y);
      b2.setPeak(sr, 1100, 1.1, 2.0); b2.apply(y);
    } else if (mode == 9) { // Demon (deep dark bass + cavern echo)
      b1.setHPF(sr, 45, 0.70); b1.apply(y);
      b2.setPeak(sr, 90, 0.85, 5.5); b2.apply(y);
      b3.setLPF(sr, 2800, 0.80); b3.apply(y);
      int echoD = Math.max(128, (int) (sr * 0.065f));
      float[] src = Arrays.copyOf(y, y.length);
      double p = 0;
      for (int i = 0; i < y.length; i++) {
        p += 2 * Math.PI * 26.0 / sr;
        float s = src[i] * (float) (0.85 + 0.25 * Math.sin(p));
        if (i >= echoD) s += src[i - echoD] * 0.34f;
        y[i] = (float) Math.tanh(s * 1.55f) * 0.92f;
      }
    } else if (mode == 10) { // Walkie-Talkie (authentic narrow-band radio + subtle static)
      b1.setHPF(sr, 480, 1.15); b1.apply(y);
      b2.setPeak(sr, 1400, 1.5, 5.5); b2.apply(y);
      b3.setLPF(sr, 2450, 1.15); b3.apply(y);
      Random rnd = new Random(13);
      for (int i = 0; i < y.length; i++) {
        float s = y[i];
        float gate = Math.min(1.0f, Math.abs(s) * 10.0f);
        float staticNoise = (rnd.nextFloat() * 2f - 1f) * 0.028f * gate;
        y[i] = (float) Math.tanh(s * 3.2f) * 0.74f + staticNoise;
      }
    } else if (mode == 11) { // Anime (cute bright anime voice)
      b1.setHPF(sr, 120, 0.70); b1.apply(y);
      b2.setPeak(sr, 3800, 1.0, 1.8); b2.apply(y);
    } else if (mode == 12) { // Armor Pierced (tank commander intercom + engine rumble)
      b1.setHPF(sr, 400, 1.10); b1.apply(y);
      b2.setPeak(sr, 1200, 1.6, 6.0); b2.apply(y);
      b3.setLPF(sr, 2350, 1.15); b3.apply(y);
      Random rnd = new Random(42);
      double p = 0;
      for (int i = 0; i < y.length; i++) {
        float s = y[i];
        p += 2 * Math.PI * 74.0 / sr;
        float gate = Math.min(1.0f, Math.abs(s) * 9.0f);
        float noise = (rnd.nextFloat() * 2f - 1f) * 0.040f * gate + (float) Math.sin(p) * 0.032f * gate;
        y[i] = (float) Math.tanh(s * 3.6f + 0.08f) * 0.70f + noise;
      }
    }
  }

  private static void normalizeSoftLimit(float[] y) {
    if (y == null || y.length == 0) return;
    double sumSq = 0.0;
    int active = 0;
    for (float v : y) {
      float a = Math.abs(v);
      if (a > 0.012f) {
        sumSq += v * v;
        active++;
      }
    }
    float rms = (active > 32) ? (float) Math.sqrt(sumSq / active) : 0.05f;
    float targetRms = 0.19f;
    float gain = Math.max(0.5f, Math.min(4.5f, targetRms / Math.max(0.01f, rms)));
    for (int i = 0; i < y.length; i++) {
      float s = y[i] * gain;
      y[i] = (float) Math.tanh(s * 0.92f) * 0.95f;
    }
  }
}
