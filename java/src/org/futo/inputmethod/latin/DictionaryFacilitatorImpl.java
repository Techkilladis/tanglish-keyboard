/*
7 * Copyright (C) 2013 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.futo.inputmethod.latin;

import android.Manifest;
import android.content.Context;
import android.text.TextUtils;
import android.util.Log;
import android.util.LruCache;

import androidx.annotation.NonNull;

import org.futo.inputmethod.annotations.UsedForTesting;
import org.futo.inputmethod.keyboard.Keyboard;
import org.futo.inputmethod.keyboard.KeyboardId;
import org.futo.inputmethod.keyboard.KeyboardLayout;
import org.futo.inputmethod.latin.NgramContext.WordInfo;
import org.futo.inputmethod.latin.SuggestedWords.SuggestedWordInfo;
import org.futo.inputmethod.latin.common.ComposedData;
import org.futo.inputmethod.latin.common.Constants;
import org.futo.inputmethod.latin.common.StringUtils;
import org.futo.inputmethod.latin.permissions.PermissionsUtil;
import org.futo.inputmethod.latin.personalization.LearnedWordPromoter;
import org.futo.inputmethod.latin.personalization.PersonalizationBackup;
import org.futo.inputmethod.latin.personalization.UserHistoryDictionary;
import org.futo.inputmethod.latin.personalization.WordPairContextTracker;
import org.futo.inputmethod.latin.uix.PersonalWord;
import org.futo.inputmethod.latin.uix.UserDictionaryIO;
import org.futo.inputmethod.latin.tanglish.TamilFrequencyIndex;
import org.futo.inputmethod.latin.tanglish.TamilTransliterationEngine;
import org.futo.inputmethod.latin.tanglish.TamilTransliterator;
import org.futo.inputmethod.latin.settings.Settings;
import org.futo.inputmethod.latin.settings.SettingsValues;
import org.futo.inputmethod.latin.settings.SettingsValuesForSuggestion;
import org.futo.inputmethod.latin.utils.ExecutorUtils;
import org.futo.inputmethod.latin.utils.SuggestionResults;

import java.io.File;
import java.lang.ref.WeakReference;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

/**
 * Facilitates interaction with different kinds of dictionaries. Provides APIs
 * to instantiate and select the correct dictionaries (based on language or account),
 * update entries and fetch suggestions.
 *
 * Currently AndroidSpellCheckerService and LatinIME both use DictionaryFacilitator as
 * a client for interacting with dictionaries.
 */
public class DictionaryFacilitatorImpl implements DictionaryFacilitator {
    // TODO: Consolidate dictionaries in native code.
    public static final String TAG = DictionaryFacilitatorImpl.class.getSimpleName();

    // HACK: This threshold is being used when adding a capitalized entry in the User History
    // dictionary.
    private static final int CAPITALIZED_FORM_MAX_PROBABILITY_FOR_INSERT = 140;

    @androidx.annotation.Nullable
    private EmailDictionary mEmailDictionary = null;
    private List<DictionaryGroup> mDictionaryGroups = new ArrayList<>();
    private final LearnedWordPromoter mLearnedWordPromoter = new LearnedWordPromoter(
            Locale.getDefault(),
            this::isWordInBaseLexiconExactCase,
            word -> kotlin.Unit.INSTANCE,
            512,
            () -> {
                invalidateSwipeTries();
                return kotlin.Unit.INSTANCE;
            }
    );
    private final WordPairContextTracker mWordPairContextTracker = new WordPairContextTracker();
    private final TamilTransliterationEngine mTamilTransliterationEngine =
            new TamilTransliterationEngine(
                    new TamilTransliterator(),
                    TamilFrequencyIndex.INSTANCE,
                    mWordPairContextTracker);
    public static final String PERSONALIZATION_STATE_FILENAME = "tanglish_personalization_state.json";
    private static WeakReference<DictionaryFacilitatorImpl> sActiveInstance = new WeakReference<>(null);
    @Nullable
    private File mPersonalizationStateFile = null;
    private boolean mPersonalizationLoaded = false;
    private boolean mIsPersonalizationLearningAllowed = true;
    private volatile CountDownLatch mLatchForWaitingLoadingMainDictionaries = new CountDownLatch(0);
    // To synchronize assigning mDictionaryGroup to ensure closing dictionaries.
    private final Object mLock = new Object();

    public static final Map<String, Class<? extends ExpandableBinaryDictionary>>
            DICT_TYPE_TO_CLASS = new HashMap<>();

    static {
        DICT_TYPE_TO_CLASS.put(Dictionary.TYPE_EMAIL, EmailDictionary.class);
        DICT_TYPE_TO_CLASS.put(Dictionary.TYPE_USER_HISTORY, UserHistoryDictionary.class);
        DICT_TYPE_TO_CLASS.put(Dictionary.TYPE_USER, UserBinaryDictionary.class);
    }

    private static final String DICT_FACTORY_METHOD_NAME = "getDictionary";
    private static final Class<?>[] DICT_FACTORY_METHOD_ARG_TYPES =
            new Class[] { Context.class, Locale.class, File.class, String.class, String.class };


    public static SwipeDecoderDictionary swipeDecoderDictionary = null;

    private LruCache<String, Boolean> mValidSpellingWordReadCache;
    private LruCache<String, Boolean> mValidSpellingWordWriteCache;

    private static boolean sTriesAreInvalid = false;
    private static volatile boolean sPersonalDictionaryDirty = true;
    @Nullable
    private Context mAppContext = null;
    private volatile List<PersonalWord> mCachedPersonalWords = Collections.emptyList();
    @Nullable
    private Supplier<List<PersonalWord>> mPersonalWordsProviderForTesting = null;
    public static void invalidateSwipeTries() {
        sTriesAreInvalid = true;
        if (swipeDecoderDictionary != null) {
            swipeDecoderDictionary.invalidateTries();
        }
    }

    public static void onAnyBinaryDictionaryClosed() {
        invalidateSwipeTries();
    }

    public static void onPersonalDictionaryChanged() {
        sPersonalDictionaryDirty = true;
        invalidateSwipeTries();
        final DictionaryFacilitatorImpl active = sActiveInstance.get();
        if (active != null) {
            active.mCachedPersonalWords = Collections.emptyList();
            for (final DictionaryGroup group : active.mDictionaryGroups) {
                final Dictionary userDict = group.getDict(Dictionary.TYPE_USER);
                if (userDict instanceof ExpandableBinaryDictionary) {
                    final ExpandableBinaryDictionary expandable = (ExpandableBinaryDictionary) userDict;
                    expandable.setNeedsToRecreate();
                    expandable.reloadDictionaryIfRequired();
                }
            }
        }
    }

    @UsedForTesting
    public static boolean isSwipeTriesInvalidForTesting() {
        return sTriesAreInvalid;
    }

    @UsedForTesting
    public static void resetSwipeTriesInvalidForTesting() {
        sTriesAreInvalid = false;
    }

    @Override
    public void setValidSpellingWordReadCache(final LruCache<String, Boolean> cache) {
        mValidSpellingWordReadCache = cache;
    }

    @Override
    public void setValidSpellingWordWriteCache(final LruCache<String, Boolean> cache) {
        mValidSpellingWordWriteCache = cache;
    }

    @Override
    public boolean isForLocales(final List<Locale> locales) {
        if(locales.size() != mDictionaryGroups.size()) return false;
        for(int i=0; i<locales.size(); i++) {
            if(locales.get(i) != mDictionaryGroups.get(i).mLocale) return false;
        }

        return true;
    }

    //@Override
    public boolean isForLocale(final Locale locale) {
        for(int i=0; i<mDictionaryGroups.size(); i++) {
            if(locale == mDictionaryGroups.get(i).mLocale) return true;
        }

        return false;
    }

    /**
     * Returns whether this facilitator is exactly for this account.
     *
     * @param account the account to test against.
     */
    public boolean isForAccount(@Nullable final String account) {
        if(mDictionaryGroups.isEmpty()) return false;

        return TextUtils.equals(mDictionaryGroups.get(0).mAccount, account);
    }

    /**
     * A group of dictionaries that work together for a single language.
     */
    private static class DictionaryGroup {
        // TODO: Add null analysis annotations.
        // TODO: Run evaluation to determine a reasonable value for these constants. The current
        // values are ad-hoc and chosen without any particular care or methodology.
        public static final float WEIGHT_FOR_MOST_PROBABLE_LANGUAGE = 1.0f;
        public static final float WEIGHT_FOR_GESTURING_IN_NOT_MOST_PROBABLE_LANGUAGE = 0.3f;
        public static final float WEIGHT_FOR_TYPING_IN_NOT_MOST_PROBABLE_LANGUAGE = 0.8f;

        /**
         * The locale associated with the dictionary group.
         */
        @Nullable public final Locale mLocale;

        /**
         * The user account associated with the dictionary group.
         */
        @Nullable public final String mAccount;

        @Nullable private Dictionary mMainDict;
        private Dictionary mEmojiDict;
        // Confidence that the most probable language is actually the language the user is
        // typing in. For now, this is simply the number of times a word from this language
        // has been committed in a row.
        private int mConfidence = 0;

        public float mWeightForTypingInLocale = WEIGHT_FOR_MOST_PROBABLE_LANGUAGE;
        public float mWeightForGesturingInLocale = WEIGHT_FOR_MOST_PROBABLE_LANGUAGE;
        public final ConcurrentHashMap<String, ExpandableBinaryDictionary> mSubDictMap =
                new ConcurrentHashMap<>();

        public DictionaryGroup() {
            this(null /* locale */, null /* mainDict */, null /* account */,
                    Collections.<String, ExpandableBinaryDictionary>emptyMap() /* subDicts */);
        }

        public DictionaryGroup(@Nullable final Locale locale,
                @Nullable final Dictionary mainDict,
                @Nullable final String account,
                final Map<String, ExpandableBinaryDictionary> subDicts) {
            mLocale = locale;
            mAccount = account;
            // The main dictionary can be asynchronously loaded.
            setMainDict(mainDict);
            for (final Map.Entry<String, ExpandableBinaryDictionary> entry : subDicts.entrySet()) {
                setSubDict(entry.getKey(), entry.getValue());
            }

            mEmojiDict = new EmojiDictionary(locale);
        }

        private void setSubDict(final String dictType, final ExpandableBinaryDictionary dict) {
            if (dict != null) {
                mSubDictMap.put(dictType, dict);
            }
        }

        public void setMainDict(final Dictionary mainDict) {
            // Close old dictionary if exists. Main dictionary can be assigned multiple times.
            final Dictionary oldDict = mMainDict;
            mMainDict = mainDict;
            if (oldDict != null && mainDict != oldDict) {
                oldDict.close();
            }
        }

        public Dictionary getDict(final String dictType) {
            if (Dictionary.TYPE_MAIN.equals(dictType)) {
                return mMainDict;
            }else if (Dictionary.TYPE_EMOJI.equals(dictType)) {
                return mEmojiDict;
            }else {
                return getSubDict(dictType);
            }
        }

        public ExpandableBinaryDictionary getSubDict(final String dictType) {
            return mSubDictMap.get(dictType);
        }

        public boolean hasDict(final String dictType, @Nullable final String account) {
            if (Dictionary.TYPE_MAIN.equals(dictType)) {
                return mMainDict != null;
            } else if (Dictionary.TYPE_EMOJI.equals(dictType)) {
                return mEmojiDict != null;
            }
            if (Dictionary.TYPE_USER_HISTORY.equals(dictType) &&
                    !TextUtils.equals(account, mAccount)) {
                // If the dictionary type is user history, & if the account doesn't match,
                // return immediately. If the account matches, continue looking it up in the
                // sub dictionary map.
                return false;
            }
            return mSubDictMap.containsKey(dictType);
        }

        public void closeDict(final String dictType) {
            final Dictionary dict;
            if (Dictionary.TYPE_MAIN.equals(dictType)) {
                dict = mMainDict;
            } else if (Dictionary.TYPE_EMOJI.equals(dictType)) {
                dict = mEmojiDict;
            } else {
                dict = mSubDictMap.remove(dictType);
            }
            if (dict != null) {
                dict.close();
            }
        }
    }

    public DictionaryFacilitatorImpl() {
    }

    @Override
    public void onStartInput() {
    }


    @Override
    public void onFinishInput(Context context) {

    }

    @Override
    public void onEmailTyped(String email) {
        SettingsValues settings = Settings.getInstance().getCurrent();
        if(!settings.isPersonalizationEnabled() || settings.mInputAttributes.mNoLearning) return;

        if(email == null) return;

        int at = email.indexOf('@');
        if (at <= 0) return;
        if (at != email.lastIndexOf('@')) return;
        if (at == email.length() - 1) return;

        String domain = email.substring(at + 1);
        if (!domain.contains(".")) return;
        if (domain.startsWith(".") || domain.endsWith(".")) return;

        if(mEmailDictionary != null) {
            mEmailDictionary.addEntryNow(NgramContext.BEGINNING_OF_SENTENCE, 32, email);
            mEmailDictionary.addEntryNow(NgramContext.EMAIL_DOMAIN, 32, domain);
        }
    }

    @Override
    public boolean isActive() {
        return !mDictionaryGroups.isEmpty() && mDictionaryGroups.get(0).mLocale != null;
    }

    @Override
    public List<Locale> getLocales() {
        final ArrayList<Locale> locales = new ArrayList<>();
        for(DictionaryGroup dictionaryGroup : mDictionaryGroups) {
            locales.add(dictionaryGroup.mLocale);
        }
        return locales;
    }

    @Override
    public Locale getPrimaryLocale() {
        if(mDictionaryGroups.isEmpty()) return Locale.ROOT;
        return mDictionaryGroups.get(0).mLocale;
    }

    @Override
    public boolean usesContacts() {
        if(mDictionaryGroups.isEmpty()) return false;
        return mDictionaryGroups.get(0).getSubDict(Dictionary.TYPE_CONTACTS) != null;
    }

    @Override
    public String getAccount() {
        return null;
    }

    @Nullable
    private static ExpandableBinaryDictionary getSubDict(final String dictType,
            final Context context, final Locale locale, final File dictFile,
            final String dictNamePrefix, @Nullable final String account) {
        final Class<? extends ExpandableBinaryDictionary> dictClass =
                DICT_TYPE_TO_CLASS.get(dictType);
        if (dictClass == null) {
            return null;
        }
        try {
            final Method factoryMethod = dictClass.getMethod(DICT_FACTORY_METHOD_NAME,
                    DICT_FACTORY_METHOD_ARG_TYPES);
            final Object dict = factoryMethod.invoke(null /* obj */,
                    new Object[] { context, locale, dictFile, dictNamePrefix, account });
            return (ExpandableBinaryDictionary) dict;
        } catch (final NoSuchMethodException | SecurityException | IllegalAccessException
                | IllegalArgumentException | InvocationTargetException e) {
            Log.e(TAG, "Cannot create dictionary: " + dictType, e);
            return null;
        }
    }

    @Nullable
    static DictionaryGroup findDictionaryGroupWithLocale(final List<DictionaryGroup> dictionaryGroups,
            final Locale locale) {
        for(DictionaryGroup dictionaryGroup : dictionaryGroups) {
            if(locale.equals(dictionaryGroup.mLocale)) return dictionaryGroup;
        }
        return null;
    }

    @Nullable
    public static DictionaryFacilitatorImpl getActiveInstance() {
        return sActiveInstance.get();
    }

    private void loadPersonalizationStateIfNeeded(@Nonnull final Context context) {
        if (mPersonalizationStateFile == null) {
            mPersonalizationStateFile = new File(context.getFilesDir(), PERSONALIZATION_STATE_FILENAME);
        }
        if (mPersonalizationLoaded) return;
        mPersonalizationLoaded = true;
        if (!mPersonalizationStateFile.exists()) return;
        try {
            PersonalizationBackup.INSTANCE.importFromFile(
                    mPersonalizationStateFile,
                    mLearnedWordPromoter,
                    mWordPairContextTracker,
                    false);
        } catch (final Exception e) {
            Log.w(TAG, "Failed to load personalization state", e);
        }
    }

    private void savePersonalizationState() {
        if (mPersonalizationStateFile == null || !mIsPersonalizationLearningAllowed) return;
        try {
            PersonalizationBackup.INSTANCE.exportToFile(
                    mPersonalizationStateFile,
                    mLearnedWordPromoter,
                    mWordPairContextTracker);
        } catch (final Exception e) {
            Log.w(TAG, "Failed to save personalization state", e);
        }
    }

    @Override
    public void resetDictionaries(
            final Context context,
            final List<Locale> newLocales,
            final boolean useContactsDict,
            final boolean usePersonalizedDicts,
            final boolean forceReloadAllDictionaries,
            @Nullable final String account,
            final String dictNamePrefix,
            @Nullable final DictionaryInitializationListener listener) {

        sActiveInstance = new WeakReference<>(this);
        mAppContext = context.getApplicationContext() != null ? context.getApplicationContext() : context;
        mIsPersonalizationLearningAllowed = usePersonalizedDicts;
        if (usePersonalizedDicts) {
            loadPersonalizationStateIfNeeded(context);
        }
        mPrevKeyboard = null;
        if(DictionaryFacilitatorImpl.swipeDecoderDictionary == null) {
            DictionaryFacilitatorImpl.swipeDecoderDictionary = new SwipeDecoderDictionary(context, Locale.ENGLISH);
        }

        final HashMap<Locale, ArrayList<String>> existingDictionariesToCleanup = new HashMap<>();
        // TODO: Make subDictTypesToUse configurable by resource or a static final list.
        final HashSet<String> subDictTypesToUse = new HashSet<>();
        subDictTypesToUse.add(Dictionary.TYPE_USER);

        // Do not use contacts dictionary if we do not have permissions to read contacts.
        final boolean contactsPermissionGranted = PermissionsUtil.checkAllPermissionsGranted(
                context, Manifest.permission.READ_CONTACTS);
        if (useContactsDict && contactsPermissionGranted) {
            subDictTypesToUse.add(Dictionary.TYPE_CONTACTS);
        }
        if (usePersonalizedDicts) {
            subDictTypesToUse.add(Dictionary.TYPE_USER_HISTORY);
        }

        if(usePersonalizedDicts && (forceReloadAllDictionaries || mEmailDictionary == null)) {
            if(mEmailDictionary != null) mEmailDictionary.close();
            mEmailDictionary = new EmailDictionary(context);
        }else if(!usePersonalizedDicts && mEmailDictionary != null) {
            mEmailDictionary.close();
            mEmailDictionary = null;
        }

        // Gather all dictionaries. We'll remove them from the list to clean up later.
        for(DictionaryGroup group : mDictionaryGroups) {
            final ArrayList<String> dictTypeForLocale = new ArrayList<>();
            existingDictionariesToCleanup.put(group.mLocale, dictTypeForLocale);
            for (final String dictType : DYNAMIC_DICTIONARY_TYPES) {
                if (group.hasDict(dictType, account)) {
                    dictTypeForLocale.add(dictType);
                }
            }
            if (group.hasDict(Dictionary.TYPE_MAIN, account)) {
                dictTypeForLocale.add(Dictionary.TYPE_MAIN);
            }
        }

        mTrieCorrespondingGroups = null;
        ArrayList<DictionaryGroup> newDictionaryGroups = new ArrayList<>();
        for(Locale newLocale : newLocales) {
            final DictionaryGroup dictionaryGroupForLocale =
                    findDictionaryGroupWithLocale(mDictionaryGroups, newLocale);
            final ArrayList<String> dictTypesToCleanupForLocale =
                    existingDictionariesToCleanup.getOrDefault(newLocale, new ArrayList<>());
            final boolean noExistingDictsForThisLocale = (null == dictionaryGroupForLocale);

            final Dictionary mainDict;
            if (forceReloadAllDictionaries || noExistingDictsForThisLocale
                    || !dictionaryGroupForLocale.hasDict(Dictionary.TYPE_MAIN, account)) {
                mainDict = null;
            } else {
                mainDict = dictionaryGroupForLocale.getDict(Dictionary.TYPE_MAIN);
                dictTypesToCleanupForLocale.remove(Dictionary.TYPE_MAIN);
            }

            final Map<String, ExpandableBinaryDictionary> subDicts = new HashMap<>();
            for (final String subDictType : subDictTypesToUse) {
                final ExpandableBinaryDictionary subDict;
                if (noExistingDictsForThisLocale
                        || !dictionaryGroupForLocale.hasDict(subDictType, account)
                        || forceReloadAllDictionaries) {
                    // Create a new dictionary.
                    subDict = getSubDict(subDictType, context, newLocale, null /* dictFile */,
                            dictNamePrefix, account);
                } else {
                    // Reuse the existing dictionary, and don't close it at the end
                    subDict = dictionaryGroupForLocale.getSubDict(subDictType);
                    dictTypesToCleanupForLocale.remove(subDictType);
                }
                subDicts.put(subDictType, subDict);
            }
            DictionaryGroup newDictionaryGroup =
                    new DictionaryGroup(newLocale, mainDict, account, subDicts);

            newDictionaryGroups.add(newDictionaryGroup);
        }

        if(forceReloadAllDictionaries) UserHistoryDictionary.forceUncleanClose = true;
        try {
            // Replace Dictionaries.
            final List<DictionaryGroup> oldDictionaryGroups;
            synchronized (mLock) {
                oldDictionaryGroups = mDictionaryGroups;
                mDictionaryGroups = newDictionaryGroups;

                for (DictionaryGroup dictionaryGroup : newDictionaryGroups) {
                    final Dictionary mainDict = dictionaryGroup.getDict(Dictionary.TYPE_MAIN);
                    if (mainDict == null || !mainDict.isInitialized()) {
                        asyncReloadUninitializedMainDictionaries(context, dictionaryGroup.mLocale, listener);
                    }
                }
            }

            if (listener != null) {
                listener.onUpdateMainDictionaryAvailability(hasAtLeastOneInitializedMainDictionary());
            }

            // Clean up old dictionaries.
            for (final Locale localeToCleanUp : existingDictionariesToCleanup.keySet()) {
                final ArrayList<String> dictTypesToCleanUp =
                        existingDictionariesToCleanup.get(localeToCleanUp);
                final DictionaryGroup dictionarySetToCleanup =
                        findDictionaryGroupWithLocale(oldDictionaryGroups, localeToCleanUp);
                for (final String dictType : dictTypesToCleanUp) {
                    dictionarySetToCleanup.closeDict(dictType);
                }
            }
        } finally {
            UserHistoryDictionary.forceUncleanClose = false;
        }

        if (mValidSpellingWordWriteCache != null) {
            mValidSpellingWordWriteCache.evictAll();
        }
    }

    private void asyncReloadUninitializedMainDictionaries(final Context context,
            final Locale locale, final DictionaryInitializationListener listener) {
        final CountDownLatch latchForWaitingLoadingMainDictionary = new CountDownLatch(1);
        mLatchForWaitingLoadingMainDictionaries = latchForWaitingLoadingMainDictionary;
        ExecutorUtils.getBackgroundExecutor(ExecutorUtils.KEYBOARD).execute(new Runnable() {
            @Override
            public void run() {
                doReloadUninitializedMainDictionaries(
                        context, locale, listener, latchForWaitingLoadingMainDictionary);
            }
        });
    }

    void doReloadUninitializedMainDictionaries(final Context context, final Locale locale,
            final DictionaryInitializationListener listener,
            final CountDownLatch latchForWaitingLoadingMainDictionary) {
        final DictionaryGroup dictionaryGroup =
                findDictionaryGroupWithLocale(mDictionaryGroups, locale);
        if (null == dictionaryGroup) {
            // This should never happen, but better safe than crashy
            Log.w(TAG, "Expected a dictionary group for " + locale + " but none found");
            return;
        }
        final Dictionary mainDict =
                DictionaryFactory.createMainDictionaryFromManager(context, locale);
        synchronized (mLock) {
            if (locale.equals(dictionaryGroup.mLocale)) {
                dictionaryGroup.setMainDict(mainDict);
            } else {
                // Dictionary facilitator has been reset for another locale.
                mainDict.close();
            }
        }
        if (listener != null) {
            listener.onUpdateMainDictionaryAvailability(hasAtLeastOneInitializedMainDictionary());
        }
        latchForWaitingLoadingMainDictionary.countDown();
    }

    @UsedForTesting
    public void resetDictionariesForTesting(final Context context, final Locale locale,
            final ArrayList<String> dictionaryTypes, final HashMap<String, File> dictionaryFiles,
            final Map<String, Map<String, String>> additionalDictAttributes,
            @Nullable final String account) { // TODO Test multiple locales
        Dictionary mainDictionary = null;
        final Map<String, ExpandableBinaryDictionary> subDicts = new HashMap<>();

        for (final String dictType : dictionaryTypes) {
            if (dictType.equals(Dictionary.TYPE_MAIN)) {
                mainDictionary = DictionaryFactory.createMainDictionaryFromManager(context,
                        locale);
            } else {
                final File dictFile = dictionaryFiles.get(dictType);
                final ExpandableBinaryDictionary dict = getSubDict(
                        dictType, context, locale, dictFile, "" /* dictNamePrefix */, account);
                if (additionalDictAttributes.containsKey(dictType)) {
                    dict.clearAndFlushDictionaryWithAdditionalAttributes(
                            additionalDictAttributes.get(dictType));
                }
                if (dict == null) {
                    throw new RuntimeException("Unknown dictionary type: " + dictType);
                }
                dict.reloadDictionaryIfRequired();
                dict.waitAllTasksForTests();
                subDicts.put(dictType, dict);
            }
        }
        mDictionaryGroups = new ArrayList<>();
        mDictionaryGroups.add(new DictionaryGroup(locale, mainDictionary, account, subDicts));
    }

    public void closeDictionaries() {
        savePersonalizationState();
        final List<DictionaryGroup> dictionaryGroupsToClose;
        synchronized (mLock) {
            dictionaryGroupsToClose = mDictionaryGroups;
            mDictionaryGroups = new ArrayList<>();
        }

        for(DictionaryGroup dictionaryGroupToClose : dictionaryGroupsToClose) {
            for (final String dictType : ALL_DICTIONARY_TYPES) {
                dictionaryGroupToClose.closeDict(dictType);
            }
        }
    }

    @UsedForTesting
    public ExpandableBinaryDictionary getSubDictForTesting(final String dictName) {
        if(mDictionaryGroups.isEmpty()) return null;
        return mDictionaryGroups.get(0).getSubDict(dictName);
    }

    // The main dictionaries are loaded asynchronously.  Don't cache the return value
    // of these methods.
    public boolean hasAtLeastOneInitializedMainDictionary() {
        for(DictionaryGroup dictionaryGroup : mDictionaryGroups) {
            final Dictionary mainDict = dictionaryGroup.getDict(Dictionary.TYPE_MAIN);
            if (mainDict != null && mainDict.isInitialized()) {
                return true;
            }
        }
        return false;
    }

    public boolean hasAtLeastOneUninitializedMainDictionary() {
        for(DictionaryGroup dictionaryGroup : mDictionaryGroups) {
            final Dictionary mainDict = dictionaryGroup.getDict(Dictionary.TYPE_MAIN);
            if (mainDict == null || !mainDict.isInitialized()) {
                return true;
            }
        }
        return false;
    }

    public void waitForLoadingMainDictionaries(final long timeout, final TimeUnit unit)
            throws InterruptedException {
        mLatchForWaitingLoadingMainDictionaries.await(timeout, unit);
    }

    @UsedForTesting
    public void waitForLoadingDictionariesForTesting(final long timeout, final TimeUnit unit)
            throws InterruptedException {
        waitForLoadingMainDictionaries(timeout, unit);
        if(mDictionaryGroups.isEmpty()) return; // TODO
        for (final ExpandableBinaryDictionary dict : mDictionaryGroups.get(0).mSubDictMap.values()) {
            dict.waitAllTasksForTests();
        }
    }

    //public Locale getProbableLocaleFromNgramContext(final NgramContext ngramContext) {
    //    ngramContext.getPrevWordCount()
    //}

    @Override
    public void onWordCommitted(final String suggestion) {
        final String[] words = suggestion.split(Constants.WORD_SEPARATOR);

        for(String word : words) {
            final ArrayList<DictionaryGroup> dictionariesValidForWord = new ArrayList<>();
            for (DictionaryGroup dictionaryGroup : mDictionaryGroups) {
                if (dictionaryGroup.mLocale == null) {
                    continue;
                }
                for (final String dictType : ALL_DICTIONARY_TYPES) {
                    final Dictionary dictionary = dictionaryGroup.getDict(dictType);
                    if (null == dictionary) continue;

                    if (dictionary.isValidWord(word)) {
                        dictionariesValidForWord.add(dictionaryGroup);
                    }
                }
            }

            // Only change confidences if any dictionary contains this word. If none contain it,
            // keep the confidences the way they were before.
            boolean anyContain = false;
            for (DictionaryGroup dictionaryGroup : mDictionaryGroups) {
                if (dictionariesValidForWord.contains(dictionaryGroup)) {
                    anyContain = true;
                    break;
                }
            }
            if(anyContain) {
                for (DictionaryGroup dictionaryGroup : mDictionaryGroups) {
                    if (dictionariesValidForWord.contains(dictionaryGroup)) {
                        dictionaryGroup.mConfidence += 1;
                    } else {
                        dictionaryGroup.mConfidence = 0;
                    }
                }
            }
        }
    }

    @Override
    public Locale getMostConfidentLocale() {
        DictionaryGroup maxDictionary = null;
        for(DictionaryGroup dictionaryGroup : mDictionaryGroups) {
            if(dictionaryGroup.mLocale == null) continue;
            if(maxDictionary == null || dictionaryGroup.mConfidence > maxDictionary.mConfidence) {
                maxDictionary = dictionaryGroup;
            }
        }

        if(maxDictionary == null) {
            return Locale.ROOT;
        } else {
            return maxDictionary.mLocale;
        }
    }

    @Override
    public void addToUserHistory(final String suggestion, final boolean wasAutoCapitalized,
            @Nonnull final NgramContext ngramContext, final long timeStampInSeconds,
            final boolean blockPotentiallyOffensive) {
        addToUserHistory(suggestion, wasAutoCapitalized, ngramContext, timeStampInSeconds,
                blockPotentiallyOffensive, false /* isExplicitCandidateTap */);
    }

    @Override
    public void addToUserHistory(final String suggestion, final boolean wasAutoCapitalized,
            @Nonnull final NgramContext ngramContext, final long timeStampInSeconds,
            final boolean blockPotentiallyOffensive, final boolean isExplicitCandidateTap) {
        final SettingsValues currentSettings = Settings.getInstance().getCurrent();
        final boolean isLearningAllowed = currentSettings == null || currentSettings.isPersonalizationEnabled();
        if (!isLearningAllowed) {
            return;
        }

        final String[] words = suggestion.split(Constants.WORD_SEPARATOR);
        NgramContext ngramContextForCurrentWord = ngramContext;

        DictionaryGroup mostConfidentDictionary = findDictionaryGroupWithLocale(mDictionaryGroups,
                getMostConfidentLocale());
        if(mostConfidentDictionary == null) return;
        if(mostConfidentDictionary.mConfidence == 0 && mDictionaryGroups.size() > 1) return;
        mLearnedWordPromoter.setLocale(mostConfidentDictionary.mLocale);
        mWordPairContextTracker.setLocale(mostConfidentDictionary.mLocale);
        mIsPersonalizationLearningAllowed = isLearningAllowed;
        boolean shouldSavePersonalization = false;
        for (int i = 0; i < words.length; i++) {
            final String currentWord = words[i];
            final boolean wasCurrentWordAutoCapitalized = i == 0 && wasAutoCapitalized;
            final String prevWord = extractPreviousWord(ngramContextForCurrentWord);
            mWordPairContextTracker.recordWordPair(prevWord, currentWord, isLearningAllowed);
            mTamilTransliterationEngine.recordCommittedWord(currentWord, isLearningAllowed);
            final LearnedWordPromoter.PromotionResult result = mLearnedWordPromoter.recordCommittedWord(
                    currentWord, wasCurrentWordAutoCapitalized, isExplicitCandidateTap, isLearningAllowed);
            if (result == LearnedWordPromoter.PromotionResult.PROMOTED
                    || result == LearnedWordPromoter.PromotionResult.ALREADY_IN_LEXICON) {
                shouldSavePersonalization = shouldSavePersonalization
                        || result == LearnedWordPromoter.PromotionResult.PROMOTED;
                final String wordToPersist = wasCurrentWordAutoCapitalized
                        ? currentWord.toLowerCase(mostConfidentDictionary.mLocale)
                        : mLearnedWordPromoter.getPreferredCasing(currentWord);
                putWordIntoValidSpellingWordCache("addToUserHistory", wordToPersist);
                addWordToUserHistory(mostConfidentDictionary, ngramContextForCurrentWord, wordToPersist,
                        wasCurrentWordAutoCapitalized, (int) timeStampInSeconds,
                        blockPotentiallyOffensive);
            }
            ngramContextForCurrentWord =
                    ngramContextForCurrentWord.getNextNgramContext(new WordInfo(currentWord));
        }
        if (shouldSavePersonalization) {
            savePersonalizationState();
        }
    }

    private boolean isWordInBaseLexiconExactCase(final String word) {
        final int maxFreq = getFrequency(word);
        if (maxFreq <= 0) {
            return false;
        }
        final String lowerCasedWord = word.toLowerCase(getPrimaryLocale());
        if (!word.equals(lowerCasedWord)) {
            final int lowerCaseFreq = getFrequency(lowerCasedWord);
            if (maxFreq < lowerCaseFreq && lowerCaseFreq >= CAPITALIZED_FORM_MAX_PROBABILITY_FOR_INSERT) {
                return false;
            }
        }
        return true;
    }

    private void putWordIntoValidSpellingWordCache(
            @Nonnull final String caller,
            @Nonnull final String originalWord) {
        if (mValidSpellingWordWriteCache == null) {
            return;
        }

        final String lowerCaseWord = originalWord.toLowerCase(getPrimaryLocale());
        final boolean lowerCaseValid = isValidSpellingWord(lowerCaseWord);
        mValidSpellingWordWriteCache.put(lowerCaseWord, lowerCaseValid);

        final String capitalWord =
                StringUtils.capitalizeFirstAndDowncaseRest(originalWord, getPrimaryLocale());
        final boolean capitalValid;
        if (lowerCaseValid) {
            // The lower case form of the word is valid, so the upper case must be valid.
            capitalValid = true;
        } else {
            capitalValid = isValidSpellingWord(capitalWord);
        }
        mValidSpellingWordWriteCache.put(capitalWord, capitalValid);
    }

    private void addWordToUserHistory(final DictionaryGroup dictionaryGroup,
            final NgramContext ngramContext, final String word, final boolean wasAutoCapitalized,
            final int timeStampInSeconds, final boolean blockPotentiallyOffensive) {
        final ExpandableBinaryDictionary userHistoryDictionary =
                dictionaryGroup.getSubDict(Dictionary.TYPE_USER_HISTORY);
        if (userHistoryDictionary == null || !isForLocale(userHistoryDictionary.mLocale)) {
            return;
        }
        final int maxFreq = getFrequency(word);
        if (maxFreq == 0 && blockPotentiallyOffensive) {
            return;
        }
        final String lowerCasedWord = word.toLowerCase(dictionaryGroup.mLocale);
        final String secondWord;
        if (wasAutoCapitalized) {
            if (isValidSuggestionWord(word) && !isValidSuggestionWord(lowerCasedWord)) {
                // If the word was auto-capitalized and exists only as a capitalized word in the
                // dictionary, then we must not downcase it before registering it. For example,
                // the name of the contacts in start-of-sentence position would come here with the
                // wasAutoCapitalized flag: if we downcase it, we'd register a lower-case version
                // of that contact's name which would end up popping in suggestions.
                secondWord = word;
            } else {
                // If however the word is not in the dictionary, or exists as a lower-case word
                // only, then we consider that was a lower-case word that had been auto-capitalized.
                secondWord = lowerCasedWord;
            }
        } else {
            // Preserve the user's exact preferred casing for promoted Learned Words and acronyms.
            secondWord = word;
        }
        // We demote unrecognized words (frequency < 0, below) by specifying them as "invalid".
        // We don't add words with 0-frequency (assuming they would be profanity etc.).
        final boolean isValid = maxFreq > 0;
        UserHistoryDictionary.addToDictionary(userHistoryDictionary, ngramContext, secondWord,
                isValid, timeStampInSeconds);
    }

    private void removeWord(final String dictName, final String word) {
        if(mEmailDictionary != null) {
            mEmailDictionary.removeUnigramEntryDynamically(word);
        }
        for(DictionaryGroup dictionaryGroup : mDictionaryGroups) {
            final ExpandableBinaryDictionary dictionary = dictionaryGroup.getSubDict(dictName);
            if (dictionary != null) {
                dictionary.removeUnigramEntryDynamically(word);
            }
        }
    }

    @Override
    public void unlearnFromUserHistory(final String word,
            @Nonnull final NgramContext ngramContext, final long timeStampInSeconds,
            final int eventType) {
        // TODO: Decide whether or not to remove the word on EVENT_BACKSPACE.
        if (eventType != Constants.EVENT_BACKSPACE) {
            mLearnedWordPromoter.unlearn(word);
            mWordPairContextTracker.unlearnWord(word);
            mTamilTransliterationEngine.unlearnWord(word);
            removeWord(Dictionary.TYPE_USER_HISTORY, word);
            invalidateSwipeTries();
            savePersonalizationState();
        }

        // Update the spelling cache after unlearning. Words that are removed from user history
        // and appear in no other language model are not considered valid.
        putWordIntoValidSpellingWordCache("unlearnFromUserHistory", word.toLowerCase());
    }

    @NonNull
    @Override
    public TamilTransliterationEngine getTamilTransliterationEngine() {
        return mTamilTransliterationEngine;
    }

    @NonNull
    @Override
    public ArrayList<Integer> getValidNextCodePoints(ComposedData composedData) {
        final ArrayList<Integer> codePoints = new ArrayList<>();
        for(DictionaryGroup dictionaryGroup : mDictionaryGroups) {
            for (final String dictType : ALL_DICTIONARY_TYPES) {
                final Dictionary dictionary = dictionaryGroup.getDict(dictType);
                if (null == dictionary) continue;
                final ArrayList<Integer> codes =
                        dictionary.getNextValidCodePoints(composedData);
                if (null == codes) continue;
                codePoints.addAll(codes);
            }
        }
        return codePoints;
    }

    private void updateDictionaryGroupWeights() {
        int maxConfidence = 0;
        for(DictionaryGroup dictionaryGroup : mDictionaryGroups) {
            if(dictionaryGroup.mConfidence > maxConfidence) maxConfidence = dictionaryGroup.mConfidence;
        }

        for(DictionaryGroup dictionaryGroup : mDictionaryGroups) {
            if(dictionaryGroup.mConfidence >= maxConfidence) {
                dictionaryGroup.mWeightForTypingInLocale = DictionaryGroup.WEIGHT_FOR_MOST_PROBABLE_LANGUAGE;
                dictionaryGroup.mWeightForGesturingInLocale = DictionaryGroup.WEIGHT_FOR_MOST_PROBABLE_LANGUAGE;
            } else {
                dictionaryGroup.mWeightForTypingInLocale = DictionaryGroup.WEIGHT_FOR_TYPING_IN_NOT_MOST_PROBABLE_LANGUAGE;
                dictionaryGroup.mWeightForGesturingInLocale = DictionaryGroup.WEIGHT_FOR_GESTURING_IN_NOT_MOST_PROBABLE_LANGUAGE;
            }
        }
    }

    // TODO: Revise the way to fusion suggestion results.
    @Override
    @Nonnull public SuggestionResults getSuggestionResults(ComposedData composedData,
            NgramContext ngramContext, @Nonnull final Keyboard keyboard,
            SettingsValuesForSuggestion settingsValuesForSuggestion, int sessionId,
            int inputStyle) {

        long proximityInfoHandle = keyboard.getProximityInfo().getNativeProximityInfo();
        final SuggestionResults suggestionResults = new SuggestionResults(
                SuggestedWords.MAX_SUGGESTIONS, ngramContext.isBeginningOfSentenceContext(),
                false /* firstSuggestionExceedsConfidenceThreshold */);
        final float[] weightOfLangModelVsSpatialModel =
                new float[] { Dictionary.NOT_A_WEIGHT_OF_LANG_MODEL_VS_SPATIAL_MODEL };

        updateDictionaryGroupWeights();

        if(keyboard.mId.mMode == KeyboardId.MODE_EMAIL && mEmailDictionary != null) {
            boolean isTypingDomain = ngramContext.fullContext.contains("@");
            NgramContext ngramContextForEmail = isTypingDomain ? NgramContext.EMAIL_DOMAIN : NgramContext.BEGINNING_OF_SENTENCE;

            final ArrayList<SuggestedWordInfo> dictionarySuggestions =
                    mEmailDictionary.getSuggestions(composedData, ngramContextForEmail, proximityInfoHandle, settingsValuesForSuggestion, sessionId, 1.5f, weightOfLangModelVsSpatialModel);

            if(dictionarySuggestions != null && !dictionarySuggestions.isEmpty()) {
                ArrayList<SuggestedWordInfo> filteredSuggestions = new ArrayList<>();
                for(int i=0; i<dictionarySuggestions.size(); i++) {
                    boolean isSuggestionDomain = !dictionarySuggestions.get(i).mWord.contains("@");
                    if(isSuggestionDomain == isTypingDomain) filteredSuggestions.add(dictionarySuggestions.get(i));
                }

                suggestionResults.addAll(filteredSuggestions);
                if (null != suggestionResults.mRawSuggestions) {
                    suggestionResults.mRawSuggestions.addAll(filteredSuggestions);
                }
                return suggestionResults;
            } else {
                Log.d(TAG, "was null or empty: " + dictionarySuggestions);
            }
        }

        final String prevWord = extractPreviousWord(ngramContext);

        if(DictionaryFacilitatorImpl.swipeDecoderDictionary != null) {
            SwipeDecoderDictionary.updateKeyboard(keyboard);
            updateSwipeLayoutAndDictsIfNeeded(Settings.getInstance().getCurrent(), keyboard);

            if(SwipeDecoderDictionary.canBeUsed()) {
                SwipeDecoderDictionary.setLearnedWordsProvider(this::getLearnedWordsForSwipe);
                final ArrayList<SuggestedWordInfo> dictionarySuggestions =
                        DictionaryFacilitatorImpl.swipeDecoderDictionary.getSuggestions(composedData, ngramContext,
                            inputStyle == SuggestedWords.INPUT_STYLE_TAIL_BATCH, getTrieWeights());

                if (dictionarySuggestions != null) {
                    applyPreferredCasingToSuggestions(dictionarySuggestions);
                    applyWordPairContextRanking(prevWord, dictionarySuggestions, true /* isBatchMode */);
                    suggestionResults.addAll(dictionarySuggestions);
                    if (null != suggestionResults.mRawSuggestions) {
                        suggestionResults.mRawSuggestions.addAll(dictionarySuggestions);
                    }

                    if(!dictionarySuggestions.isEmpty())
                        addEmojiSuggestionsForSwipe(suggestionResults, dictionarySuggestions.get(0));

                    return suggestionResults;
                }
            }
        }

        for(DictionaryGroup dictionaryGroup : mDictionaryGroups) {
            for (final String dictType : ALL_DICTIONARY_TYPES) {
                final Dictionary dictionary = dictionaryGroup.getDict(dictType);
                if (null == dictionary) continue;
                final float weightForLocale = composedData.mIsBatchMode
                        ? dictionaryGroup.mWeightForGesturingInLocale
                        : dictionaryGroup.mWeightForTypingInLocale;
                final ArrayList<SuggestedWordInfo> dictionarySuggestions =
                        dictionary.getSuggestions(composedData, ngramContext,
                                proximityInfoHandle, settingsValuesForSuggestion, sessionId,
                                weightForLocale, weightOfLangModelVsSpatialModel);
                if (null == dictionarySuggestions) continue;
                applyPreferredCasingToSuggestions(dictionarySuggestions);
                applyWordPairContextRanking(prevWord, dictionarySuggestions, composedData.mIsBatchMode);
                suggestionResults.addAll(dictionarySuggestions);
                if (null != suggestionResults.mRawSuggestions) {
                    suggestionResults.mRawSuggestions.addAll(dictionarySuggestions);
                }
            }
        }
        if (!composedData.mIsBatchMode && TextUtils.isEmpty(composedData.mTypedWord) && prevWord != null) {
            addWordPairNextWordCandidates(prevWord, suggestionResults);
        }
        return suggestionResults;
    }

    @Nullable
    private static String extractPreviousWord(@Nullable final NgramContext ngramContext) {
        if (ngramContext == null || ngramContext.isNthPrevWordBeginningOfSentence(1)) {
            return null;
        }
        final CharSequence prev = ngramContext.getNthPrevWord(1);
        if (prev == null) return null;
        final String prevStr = prev.toString().trim();
        return prevStr.isEmpty() ? null : prevStr;
    }

    private SuggestedWordInfo rebuildSuggestionWithWord(final SuggestedWordInfo info,
            final String word, final int score) {
        final SuggestedWordInfo updated = new SuggestedWordInfo(
                word, info.mPrevWordsContext, score, info.mKindAndFlags,
                info.mSourceDict, info.mIndexOfTouchPointOfSecondWord,
                info.mAutoCommitFirstWordConfidence, info.mCandidateIndex,
                info.mCandidateDescription);
        updated.mOriginatesFromTransformerLM = info.mOriginatesFromTransformerLM;
        updated.mOriginatesFromSwipeModel = info.mOriginatesFromSwipeModel;
        return updated;
    }

    private void applyWordPairContextRanking(@Nullable final String prevWord,
            final ArrayList<SuggestedWordInfo> suggestions, final boolean isBatchMode) {
        if (prevWord == null || suggestions.isEmpty()) return;
        boolean anyBoosted = false;
        for (int i = 0; i < suggestions.size(); i++) {
            final SuggestedWordInfo info = suggestions.get(i);
            final int boostedScore = mWordPairContextTracker.scoreWithContext(
                    prevWord, info.mWord, info.mScore, isBatchMode);
            if (boostedScore != info.mScore) {
                suggestions.set(i, rebuildSuggestionWithWord(info, info.mWord, boostedScore));
                anyBoosted = true;
            }
        }
        if (anyBoosted) {
            Collections.sort(suggestions, (a, b) -> Integer.compare(b.mScore, a.mScore));
        }
    }

    private void addWordPairNextWordCandidates(final String prevWord,
            final SuggestionResults suggestionResults) {
        final List<WordPairContextTracker.NextWordCandidate> nextWords =
                mWordPairContextTracker.getNextWordCandidates(prevWord, SuggestedWords.MAX_SUGGESTIONS);
        if (nextWords.isEmpty()) return;

        final HashSet<String> existingLower = new HashSet<>();
        for (final SuggestedWordInfo info : suggestionResults) {
            existingLower.add(info.mWord.toLowerCase(getPrimaryLocale()));
        }
        for (final WordPairContextTracker.NextWordCandidate candidate : nextWords) {
            if (existingLower.contains(candidate.getWord())) continue;
            final String wordWithCasing = mLearnedWordPromoter.getPreferredCasing(candidate.getWord());
            final int score = mWordPairContextTracker.scoreForNextWordCandidate(candidate.getFrequency());
            final SuggestedWordInfo info = new SuggestedWordInfo(
                    wordWithCasing, prevWord, score, SuggestedWordInfo.KIND_PREDICTION,
                    null /* sourceDict */, SuggestedWordInfo.NOT_AN_INDEX,
                    SuggestedWordInfo.NOT_A_CONFIDENCE);
            suggestionResults.add(info);
            if (suggestionResults.mRawSuggestions != null) {
                suggestionResults.mRawSuggestions.add(info);
            }
            existingLower.add(candidate.getWord());
        }
    }

    private void applyPreferredCasingToSuggestions(final ArrayList<SuggestedWordInfo> suggestions) {
        for (int i = 0; i < suggestions.size(); i++) {
            final SuggestedWordInfo info = suggestions.get(i);
            final String preferred = mLearnedWordPromoter.getPreferredCasing(info.mWord);
            if (!preferred.equals(info.mWord)) {
                suggestions.set(i, rebuildSuggestionWithWord(info, preferred, info.mScore));
            }
        }
    }

    private void addEmojiSuggestionsForSwipe(SuggestionResults results, SuggestedWordInfo topWord) {
        for (DictionaryGroup dictionaryGroup : mDictionaryGroups) {
            final Dictionary emojiDict = dictionaryGroup.getDict(Dictionary.TYPE_EMOJI);

            if (emojiDict == null) continue;
            if (!(emojiDict instanceof EmojiDictionary)) continue;

            final ArrayList<SuggestedWordInfo> emojiSuggestions = ((EmojiDictionary)emojiDict)
                    .lookupEmoji(topWord.mWord, null, null);

            if (emojiSuggestions == null) continue;

            results.addAll(emojiSuggestions);
        }
    }

    public boolean isValidSpellingWord(final String word) {
        if (mValidSpellingWordReadCache != null) {
            final Boolean cachedValue = mValidSpellingWordReadCache.get(word);
            if (cachedValue != null) {
                return cachedValue;
            }
        }

        return isValidWord(word, ALL_DICTIONARY_TYPES);
    }

    public boolean isValidSuggestionWord(final String word) {
        return isValidWord(word, ALL_DICTIONARY_TYPES);
    }

    @Override
    public boolean isLearnedOrStagedWord(final String word) {
        if (word == null || word.isEmpty()) {
            return false;
        }
        return mLearnedWordPromoter.isLearnedWord(word) || mLearnedWordPromoter.isStaged(word);
    }

    private boolean isValidWord(final String word, final String[] dictionariesToCheck) {
        if (TextUtils.isEmpty(word)) {
            return false;
        }

        for(DictionaryGroup dictionaryGroup : mDictionaryGroups) {
            if (dictionaryGroup.mLocale == null) {
                continue;
            }
            for (final String dictType : dictionariesToCheck) {
                final Dictionary dictionary = dictionaryGroup.getDict(dictType);
                // Ideally the passed map would come out of a {@link java.util.concurrent.Future} and
                // would be immutable once it's finished initializing, but concretely a null test is
                // probably good enough for the time being.
                if (null == dictionary) continue;
                if (dictionary.isValidWord(word)) {
                    return true;
                }
            }
        }
        return false;
    }

    private int getFrequency(final String word) {
        if (TextUtils.isEmpty(word)) {
            return Dictionary.NOT_A_PROBABILITY;
        }
        int maxFreq = Dictionary.NOT_A_PROBABILITY;
        for(DictionaryGroup dictionaryGroup : mDictionaryGroups) {
            for (final String dictType : ALL_DICTIONARY_TYPES) {
                final Dictionary dictionary = dictionaryGroup.getDict(dictType);
                if (dictionary == null) continue;
                final int tempFreq = dictionary.getFrequency(word);
                if (tempFreq >= maxFreq) {
                    maxFreq = tempFreq;
                }
            }
        }
        return maxFreq;
    }

    private boolean clearSubDictionary(final String dictName) {
        boolean anyCleared = false;
        for(DictionaryGroup dictionaryGroup : mDictionaryGroups) {
            final ExpandableBinaryDictionary dictionary = dictionaryGroup.getSubDict(dictName);
            if (dictionary == null) {
                continue;
            }

            dictionary.clear();
            anyCleared = true;
        }
        return anyCleared;
    }

    @Override
    public boolean clearUserHistoryDictionary(final Context context) {
        if(mEmailDictionary != null) {
            mEmailDictionary.clear();
            mEmailDictionary.loadInitialContentsLocked();
            mEmailDictionary.asyncFlushBinaryDictionary();
        }

        return clearSubDictionary(Dictionary.TYPE_USER_HISTORY);
    }

    @Override
    public void dumpDictionaryForDebug(final String dictName) {
        for(DictionaryGroup dictionaryGroup : mDictionaryGroups) {
            final ExpandableBinaryDictionary dictToDump = dictionaryGroup.getSubDict(dictName);
            if (dictToDump == null) {
                Log.e(TAG, "Cannot dump " + dictName + ". "
                        + "The dictionary is not being used for suggestion or cannot be dumped.");
                continue;
            }
            dictToDump.dumpAllWordsForDebug();
        }
    }

    @Override
    @Nonnull public List<DictionaryStats> getDictionaryStats(final Context context) {
        final ArrayList<DictionaryStats> statsOfEnabledSubDicts = new ArrayList<>();
        for(DictionaryGroup dictionaryGroup : mDictionaryGroups) {
            for (final String dictType : DYNAMIC_DICTIONARY_TYPES) {
                final ExpandableBinaryDictionary dictionary = dictionaryGroup.getSubDict(dictType);
                if (dictionary == null) continue;
                statsOfEnabledSubDicts.add(dictionary.getDictionaryStats());
            }
        }
        return statsOfEnabledSubDicts;
    }

    @Override
    public void flushUserHistoryDictionaries() {
        savePersonalizationState();
        for(DictionaryGroup dictionaryGroup : mDictionaryGroups) {
            final ExpandableBinaryDictionary dictionary =
                    dictionaryGroup.getSubDict(Dictionary.TYPE_USER_HISTORY);
            if(dictionary == null) continue;
            dictionary.asyncFlushBinaryDictionary();
        }

        if(mEmailDictionary != null) {
            mEmailDictionary.asyncFlushBinaryDictionary();
        }
    }

    private void addDictionaryTries(List<Dictionary> dictList, String letters, ArrayList<Long> tries,
                                    boolean allowBadWords) {
        for(Dictionary dict : dictList) {
            long handle = 0;
            if(dict instanceof BinaryDictionary) {
                handle = ((BinaryDictionary) dict).getITrie(letters, allowBadWords);
            } else if(dict instanceof ReadOnlyBinaryDictionary) {
                handle = ((ReadOnlyBinaryDictionary) dict).getITrie(letters, allowBadWords);
            }else if(dict instanceof ExpandableBinaryDictionary) {
                handle = ((ExpandableBinaryDictionary) dict).getITrie(letters, allowBadWords);
            }else if(dict instanceof DictionaryCollection) {
                addDictionaryTries(((DictionaryCollection) dict).getDictionaries(), letters, tries, allowBadWords);
            }

            if(handle == 0) continue;
            tries.add(handle);
        }
    }

    private boolean mPrevBadWordsAllowed = false;
    private Keyboard mPrevKeyboard = null;
    private ArrayList<DictionaryGroup> mTrieCorrespondingGroups;

    private float[] getTrieWeights() {
        if(mTrieCorrespondingGroups == null) return new float[0];

        int size = mTrieCorrespondingGroups.size();
        float[] result = new float[size];

        for(int i=0; i<size; i++) {
            result[i] = mTrieCorrespondingGroups.get(i).mWeightForGesturingInLocale;
        }

        return result;
    }

    private boolean areBadWordsAllowed() {
        return !Settings.getInstance().getCurrent().mBlockPotentiallyOffensive;
    }

    @Override
    public void updateSwipeLayoutAndDictsIfNeeded(SettingsValues values, Keyboard keyboard) {
        if(swipeDecoderDictionary == null) return;

        // TODO: This could be more optimized by avoiding unnecessary recreations when
        //  isMultiLine is changed, or something else trivial has changed. Maybe also cache the
        //  resulting LayoutInfos
        boolean needsToRecreate = keyboard != mPrevKeyboard;
        if(sTriesAreInvalid) {
            needsToRecreate = true;
        }

        boolean allowBadWords = areBadWordsAllowed();
        if(mPrevBadWordsAllowed != allowBadWords) {
            needsToRecreate = true;
        }

        if(!needsToRecreate) return;

        if(!hasAtLeastOneInitializedMainDictionary()) return;
        if(keyboard == null) return;
        KeyboardLayout layout = keyboard.getKeyboardLayout();
        if(layout == null) return;

        mPrevKeyboard = keyboard;
        final LayoutInfoForModel info = LayoutInfoForModel.buildLayoutInfo(swipeDecoderDictionary.getContext(), keyboard, values);
        // Log.d("DictionaryFacilitatorImpl", "Keyboard updated... New info: " + info);

        if(info != null) {
            // Make sure to update tries
            ArrayList<Long> trieArray = new ArrayList<>();

            mTrieCorrespondingGroups = new ArrayList<>();

            for(DictionaryGroup group : mDictionaryGroups) {
                int prevLength = trieArray.size();
                ArrayList<Dictionary> dicts = new ArrayList<Dictionary>();
                dicts.add(group.getDict(Dictionary.TYPE_MAIN));
                dicts.add(group.getDict(Dictionary.TYPE_USER));
                dicts.add(group.getDict(Dictionary.TYPE_USER_HISTORY));

                addDictionaryTries(dicts, info.getLetters(), trieArray, allowBadWords);
                int newLength = trieArray.size();

                for(int i=0; i<(newLength - prevLength); i++) {
                    mTrieCorrespondingGroups.add(group);
                }
            }

            mPrevBadWordsAllowed = allowBadWords;
            swipeDecoderDictionary.updateKeyboard(new SwipeDecoderDictionary.PendingLayoutInfo(info, trieArray));
            sTriesAreInvalid = trieArray.isEmpty();
        }
    }

    @Nonnull
    public List<String> getLearnedWordsForSwipe() {
        final LinkedHashSet<String> combined = new LinkedHashSet<>(mLearnedWordPromoter.getLearnedWords());
        for (final PersonalWord personalWord : getPersonalDictionaryWords()) {
            final String word = personalWord.getWord();
            if (word != null && !word.isEmpty() && matchesActiveLocale(personalWord.getLocale())) {
                combined.add(word);
            }
        }
        return new ArrayList<>(combined);
    }

    private List<PersonalWord> getPersonalDictionaryWords() {
        if (mPersonalWordsProviderForTesting != null) {
            final List<PersonalWord> provided = mPersonalWordsProviderForTesting.get();
            return provided != null ? provided : Collections.emptyList();
        }
        if (sPersonalDictionaryDirty) {
            final Context ctx = mAppContext != null
                    ? mAppContext
                    : (swipeDecoderDictionary != null ? swipeDecoderDictionary.getContext() : null);
            if (ctx != null) {
                try {
                    mCachedPersonalWords = new UserDictionaryIO(ctx).get();
                    sPersonalDictionaryDirty = false;
                } catch (final Exception e) {
                    Log.w(TAG, "Failed to read personal dictionary words for swipe", e);
                }
            }
        }
        return mCachedPersonalWords;
    }

    private boolean matchesActiveLocale(@Nullable final String wordLocale) {
        if (wordLocale == null || wordLocale.isEmpty() || mDictionaryGroups.isEmpty()) {
            return true;
        }
        for (final DictionaryGroup group : mDictionaryGroups) {
            if (group.mLocale == null) continue;
            final String groupLocale = group.mLocale.toString();
            if (groupLocale.equals(wordLocale) || groupLocale.startsWith(wordLocale + "_")) {
                return true;
            }
        }
        return false;
    }

    @UsedForTesting
    public void setPersonalDictionaryWordsProviderForTesting(
            @Nullable final Supplier<List<PersonalWord>> provider) {
        mPersonalWordsProviderForTesting = provider;
    }

    @UsedForTesting
    public void promoteLearnedWordForTesting(@Nonnull final String word) {
        mLearnedWordPromoter.recordCommittedWord(word, false, true, true);
    }

    @Override
    public String dump(final Context context) {
        return "";
    }

    @Nonnull
    @Override
    public String exportPersonalizationBackupJson() {
        return PersonalizationBackup.INSTANCE.exportToJson(
                mLearnedWordPromoter, mWordPairContextTracker);
    }

    @Override
    public void exportPersonalizationBackupToFile(@Nonnull final File file) {
        PersonalizationBackup.INSTANCE.exportToFile(
                file, mLearnedWordPromoter, mWordPairContextTracker);
    }

    @Nonnull
    @Override
    public PersonalizationBackup.ImportResult importPersonalizationBackupJson(
            @Nonnull final String json, final boolean replaceExisting) {
        final PersonalizationBackup.ImportResult result =
                PersonalizationBackup.INSTANCE.importFromJson(
                        json, mLearnedWordPromoter, mWordPairContextTracker, replaceExisting);
        persistRestoredWordsToUserHistory(result.getRestoredWords());
        savePersonalizationState();
        return result;
    }

    @Nonnull
    @Override
    public PersonalizationBackup.ImportResult importPersonalizationBackupFromFile(
            @Nonnull final File file, final boolean replaceExisting) {
        final PersonalizationBackup.ImportResult result =
                PersonalizationBackup.INSTANCE.importFromFile(
                        file, mLearnedWordPromoter, mWordPairContextTracker, replaceExisting);
        persistRestoredWordsToUserHistory(result.getRestoredWords());
        savePersonalizationState();
        return result;
    }

    private void persistRestoredWordsToUserHistory(@Nonnull final List<String> restoredWords) {
        if (restoredWords.isEmpty()) return;
        final DictionaryGroup mostConfidentDictionary = findDictionaryGroupWithLocale(
                mDictionaryGroups, getMostConfidentLocale());
        if (mostConfidentDictionary == null) return;
        final int timestampSeconds = (int) (System.currentTimeMillis() / 1000L);
        for (final String word : restoredWords) {
            putWordIntoValidSpellingWordCache("importPersonalizationBackup", word);
            addWordToUserHistory(mostConfidentDictionary, NgramContext.EMPTY_PREV_WORDS_INFO,
                    word, false /* wasAutoCapitalized */, timestampSeconds,
                    false /* blockPotentiallyOffensive */);
        }
    }
}
