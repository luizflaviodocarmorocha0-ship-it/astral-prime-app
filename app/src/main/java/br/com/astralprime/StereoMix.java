package br.com.astralprime;

import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.ChannelMixingAudioProcessor;
import androidx.media3.common.audio.ChannelMixingMatrix;

/**
 * Som 5.1/7.1 vira estéreo dentro do app. No surround as falas ficam só no canal central: TV e TV Box
 * que anunciam 5.1 mas têm duas caixas descartavam esse canal e sobravam só música e efeitos.
 */
final class StereoMix {
    private StereoMix() { }

    private static final float FRONT = .6f, CENTER = .7f, SURROUND = .35f;

    static AudioProcessor[] processors() {
        ChannelMixingAudioProcessor mix = new ChannelMixingAudioProcessor();
        mix.putChannelMixingMatrix(ChannelMixingMatrix.create(1, 1));
        mix.putChannelMixingMatrix(ChannelMixingMatrix.create(2, 2));
        // Ordem dos canais no Android: frente E/D, centro, graves, trás E/D, lados E/D.
        put(mix, "LRC");
        put(mix, "LRlr");
        put(mix, "LRClr");
        put(mix, "LRC_lr");
        put(mix, "LRC_lrc");
        put(mix, "LRC_lrlr");
        return new AudioProcessor[]{mix};
    }

    private static void put(ChannelMixingAudioProcessor mix, String layout) {
        float[] m = new float[layout.length() * 2];
        for (int i = 0; i < layout.length(); i++) {
            char ch = layout.charAt(i);
            float left = ch == 'L' ? FRONT : ch == 'C' ? CENTER : ch == 'l' ? SURROUND : ch == 'c' ? SURROUND * .7f : 0;
            float right = ch == 'R' ? FRONT : ch == 'C' ? CENTER : ch == 'r' ? SURROUND : ch == 'c' ? SURROUND * .7f : 0;
            m[i * 2] = left;
            m[i * 2 + 1] = right;
        }
        mix.putChannelMixingMatrix(new ChannelMixingMatrix(layout.length(), 2, m));
    }
}
