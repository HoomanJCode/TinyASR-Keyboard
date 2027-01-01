package io.github.hoomanjcode.tinyasrkeyboard;

/** Android owns the selected component. Switching panels never changes it. */
public final class VoiceTypingService extends KeyboardService {
    @Override boolean startsOnVoice(){return true;}
}
