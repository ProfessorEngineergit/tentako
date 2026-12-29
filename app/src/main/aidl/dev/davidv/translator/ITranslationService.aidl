package dev.davidv.translator;

import dev.davidv.translator.ITranslationCallback;

// from Offline Translator, https://codeberg.org/davidv/offline-translator (GPL-3.0-or-later). Has to stay the same as there
interface ITranslationService {
    void translate(String textToTranslate, String fromLanguage, String toLanguage, ITranslationCallback callback);
}
