# whisper.cpp 1.9.6 encodes offset zero for language detection and again for transcription.
# Patch a build-local copy only. Keep the upstream path for explicit languages, callbacks,
# non-default context sizes and every subsequent audio window.
set(source "${WHISPER_ROOT}/src/whisper.cpp")
set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS "${source}")
file(READ "${source}" original)
string(REPLACE "// auto-detect language if not specified"
    "bool box_reuse_first_window = false;" modified "${original}")
string(REPLACE "params.language = whisper_lang_str(lang_id);"
    "params.language = whisper_lang_str(lang_id);
        box_reuse_first_window = state->exp_n_audio_ctx == 0 && params.audio_ctx == 0 &&
            !params.encoder_begin_callback && !params.abort_callback && !params.progress_callback;"
    modified "${modified}")
string(REPLACE "// encode audio features starting at offset seek
        if (!whisper_encode_internal"
    "const bool box_skip_encode = box_reuse_first_window && seek == 0;
        box_reuse_first_window = false;
        if (!box_skip_encode && !whisper_encode_internal" modified "${modified}")
if(NOT modified MATCHES "bool box_reuse_first_window" OR
   NOT modified MATCHES "box_reuse_first_window = state" OR
   NOT modified MATCHES "if .!box_skip_encode")
    message(FATAL_ERROR "Verify the Whisper encoder optimization against the pinned source")
endif()
set(generated "${CMAKE_CURRENT_BINARY_DIR}/box-whisper.cpp")
file(CONFIGURE OUTPUT "${generated}" CONTENT "@modified@" @ONLY)
set_source_files_properties("${source}" TARGET_DIRECTORY whisper PROPERTIES HEADER_FILE_ONLY TRUE)
target_sources(whisper PRIVATE "${generated}")
