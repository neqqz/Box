#include "LLMInference.h"
#include "PromptCache.h"
#include <android/log.h>
#include <cstring>
#include <iomanip>
#include <iostream>
#include <sstream>
#include <cmath>
#include <algorithm>

#define TAG "[offlineLLM-Cpp]"
#define LOGi(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGe(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

void
LLMInference::loadModel(const char *model_path, float minP, float temperature, float topP, int topK,
                        float repeatPenalty, bool storeChats, long contextSize,
                        const char *chatTemplate, int nThreads, bool useMmap, bool useMlock,
                        int nGpuLayers, int nThreadsBatch, bool kvCacheQ8,
                        bool enableSpeculativeDecoding) {
    LOGi("loading model with"
         "\n\tmodel_path = %s"
         "\n\tminP = %f"
         "\n\ttemperature = %f"
         "\n\ttopP = %f"
         "\n\ttopK = %d"
         "\n\trepeatPenalty = %f"
         "\n\tstoreChats = %d"
         "\n\tcontextSize = %li"
         "\n\tnThreads = %d"
         "\n\tnGpuLayers = %d"
         "\n\tnThreadsBatch = %d"
         "\n\tuseMmap = %d"
         "\n\tuseMlock = %d"
         "\n\tkvCacheQ8 = %d"
         "\n\tenableSpeculativeDecoding = %d",
         model_path, minP, temperature, topP, topK, repeatPenalty, storeChats, contextSize,
         nThreads, nGpuLayers, nThreadsBatch, useMmap, useMlock, kvCacheQ8,
         enableSpeculativeDecoding);

    if (ggml_backend_dev_count() == 0) {
        ggml_backend_load_all();
    }

    llama_model_params model_params = llama_model_default_params();
    model_params.use_mmap = useMmap;
    model_params.use_mlock = useMlock;
    model_params.n_gpu_layers = nGpuLayers;
    // An empty device list prevents CPU recovery from opening a lost Vulkan device.
    static ggml_backend_dev_t cpuOnly[] = {nullptr};
    if (nGpuLayers == 0) model_params.devices = cpuOnly;
    _model = llama_model_load_from_file(model_path, model_params);
    if (!_model) {
        LOGe("failed to load model from %s", model_path);
        throw std::runtime_error("loadModel() failed");
    }

    if (contextSize == 0) {
        const auto trained = llama_model_n_ctx_train(_model);
        contextSize = trained > 0 ? std::min<long>(trained, 4096L) : 2048L;
        LOGi("Automatic context size: %ld", contextSize);
    }
    llama_context_params ctx_params = llama_context_default_params();
    if (nGpuLayers == 0) {
        ctx_params.offload_kqv = false;
        ctx_params.op_offload = false;
    }
    ctx_params.n_ctx = contextSize;
    uint32_t batchSize = std::min<uint32_t>(static_cast<uint32_t>(contextSize), 512u);
    ctx_params.n_batch = batchSize;
    ctx_params.n_ubatch = batchSize;
    ctx_params.n_threads = nThreads;
    ctx_params.n_threads_batch = nThreadsBatch > 0 ? nThreadsBatch : nThreads;
    ctx_params.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_AUTO;
    if (kvCacheQ8) {
        ctx_params.type_k = GGML_TYPE_Q8_0;
        ctx_params.type_v = GGML_TYPE_Q8_0;
    }
    ctx_params.no_perf = true;
    _ctx = llama_init_from_model(_model, ctx_params);
    if (!_ctx) {
        LOGe("llama_new_context_with_model() returned null");
        throw std::runtime_error("llama_new_context_with_model() returned null");
    }

    _recurrentState = llama_model_is_recurrent(_model) || llama_model_is_hybrid(_model);
    if (enableSpeculativeDecoding && !_recurrentState) {
        _specParams = common_params_speculative{};
        _specParams.type = COMMON_SPECULATIVE_TYPE_NGRAM_SIMPLE;
        _specParams.draft.n_max = 6;
        _specParams.draft.n_min = 0;
        _specParams.ngram_simple.size_n = 8;
        // Upstream requires at least size_n candidates for a match.
        _specParams.ngram_simple.size_m = _specParams.ngram_simple.size_n;
        _specParams.ngram_simple.min_hits = 1;
        _spec = common_speculative_init(_specParams, _ctx);
        if (_spec) {
            LOGi("Self-speculative decoding (ngram-simple) initialized");
        }
    }

    llama_sampler_chain_params sampler_params = llama_sampler_chain_default_params();
    sampler_params.no_perf = true;
    _sampler = llama_sampler_chain_init(sampler_params);

    if (repeatPenalty > 1.0f) {
        llama_sampler_chain_add(_sampler, llama_sampler_init_penalties(256, repeatPenalty, 0.0f, 0.0f));
    }

    if (topK > 0) {
        llama_sampler_chain_add(_sampler, llama_sampler_init_top_k(topK));
    }

    if (topP < 1.0f) {
        llama_sampler_chain_add(_sampler, llama_sampler_init_top_p(topP, 1));
    }

    if (minP > 0.0f) {
        llama_sampler_chain_add(_sampler, llama_sampler_init_min_p(minP, 1));
    }

    llama_sampler_chain_add(_sampler, llama_sampler_init_temp(temperature));
    llama_sampler_chain_add(_sampler, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));

    _formattedMessages = std::vector<char>(llama_n_ctx(_ctx));
    _messages.clear();

    const char *tmpl = chatTemplate && *chatTemplate
        ? chatTemplate : llama_model_chat_template(_model, nullptr);
    _chatTemplate = tmpl && *tmpl ? tmpl : "chatml";
    if (_chatTemplate.find("gemma") != std::string::npos ||
        _chatTemplate.find("<start_of_turn>") != std::string::npos ||
        _chatTemplate.find("<turn|") != std::string::npos) {
        _assistantRole = "model";
    }

    this->_storeChats = storeChats;
}

void
LLMInference::addChatMessage(const char *message, const char *role) {
    const char* actualRole = role;
    if (strcmp(role, "assistant") == 0) {
        actualRole = _assistantRole.c_str();
    }
    _messages.push_back({strdup(actualRole), strdup(message)});
}

void
LLMInference::prewarmHistory() {
    if (_model == nullptr || _ctx == nullptr || _messages.empty()) {
        return;
    }
    int new_len = llama_chat_apply_template(
        _chatTemplate.c_str(),
        _messages.data(),
        _messages.size(),
        false,
        _formattedMessages.data(),
        _formattedMessages.size()
    );
    if (new_len > (int)_formattedMessages.size()) {
        _formattedMessages.resize(new_len);
        new_len = llama_chat_apply_template(
            _chatTemplate.c_str(),
            _messages.data(),
            _messages.size(),
            false,
            _formattedMessages.data(),
            _formattedMessages.size()
        );
    }
    if (new_len <= 0) {
        return;
    }
    std::string formatted(_formattedMessages.begin(), _formattedMessages.begin() + new_len);
    std::vector<llama_token> tokens = common_tokenize(llama_model_get_vocab(_model), formatted, true, true);
    if (tokens.empty()) {
        return;
    }
    int n_ctx = (int)llama_n_ctx(_ctx);
    if ((int)tokens.size() >= n_ctx) {
        tokens.resize(std::max(1, n_ctx - 1));
    }
    _historyTokens.clear();
    llama_memory_clear(llama_get_memory(_ctx), false);
    const int n_batch = (int)llama_n_batch(_ctx);
    for (int offset = 0; offset < (int)tokens.size(); offset += n_batch) {
        int count = std::min(n_batch, (int)tokens.size() - offset);
        llama_batch batch = llama_batch_get_one(tokens.data() + offset, count);
        if (llama_decode(_ctx, batch) != 0) {
            LOGe("prewarmHistory() llama_decode failed");
            return;
        }
    }
    _historyTokens = tokens;
    _nCtxUsed = (int)tokens.size();
    LOGi("prewarmHistory() warmed %d tokens", _nCtxUsed);
}

void
LLMInference::resetConversation() {
    for (llama_chat_message &msg : _messages) {
        free((void *) msg.role);
        free((void *) msg.content);
    }
    _messages.clear();
    _formattedMessages.clear();
    if (_ctx != nullptr) {
        _formattedMessages = std::vector<char>(llama_n_ctx(_ctx));
        llama_memory_clear(llama_get_memory(_ctx), false);
    }
    llama_sampler_reset(_sampler);
    _promptTokens.clear();
    _historyTokens.clear();
    _pendingTokens.clear();
    _response.clear();
    _cacheResponseTokens.clear();
    _nCtxUsed = 0;
    _responseGenerationTime = 0;
    _responseNumTokens = 0;
    _isFirstToken = true;
}

float
LLMInference::getResponseGenerationTime() const {
    if (_responseGenerationTime == 0) return 0.0f;
    return (float) _responseNumTokens / (_responseGenerationTime / 1e6);
}

int
LLMInference::getContextSizeUsed() const {
    return _nCtxUsed;
}

void
LLMInference::startCompletion(const char *query, int thinking) {
    if (!_storeChats) {
        _formattedMessages.clear();
        _formattedMessages = std::vector<char>(llama_n_ctx(_ctx));
    }
    _responseGenerationTime = 0;
    _responseNumTokens = 0;
    _isFirstToken = true;
    _response.clear();
    _cacheResponseTokens.clear();
    
    std::string queryString(query);
    if (thinking < 0 && (queryString.find("<turn|") != std::string::npos || queryString.find("<start_of_turn>") != std::string::npos)) {
         _promptTokens = common_tokenize(llama_model_get_vocab(_model), queryString, true, true);
    } else {
        addChatMessage(query, "user");

        int new_len = llama_chat_apply_template(
            _chatTemplate.c_str(),
            _messages.data(),
            _messages.size(),
            true,
            _formattedMessages.data(),
            _formattedMessages.size()
        );
        if (new_len > (int)_formattedMessages.size()) {
            _formattedMessages.resize(new_len);
            new_len = llama_chat_apply_template(
                _chatTemplate.c_str(),
                _messages.data(),
                _messages.size(),
                true,
                _formattedMessages.data(),
                _formattedMessages.size()
            );
        }
        
        std::string prompt;
        if (new_len < 0) {
            LOGe("llama_chat_apply_template() failed, using fallback formatting");
            std::stringstream fallback;
            for (auto &msg : _messages) {
                fallback << msg.role << ": " << msg.content << "\n";
            }
            fallback << _assistantRole << ":";
            prompt = fallback.str();
        } else {
            prompt.assign(_formattedMessages.begin(), _formattedMessages.begin() + new_len);
        }
        // Keep the prefetched assistant prefix in history for the next turn's KV reuse.
        if (thinking >= 0) {
            _response = thinking ? "<think>\n" : "<think>\n\n</think>\n\n";
            prompt += _response;
        }
        _promptTokens = common_tokenize(llama_model_get_vocab(_model), prompt, true, true);
    }

    if (_promptTokens.empty()) throw std::runtime_error("empty prompt");
    if (_promptTokens.size() > llama_n_ctx(_ctx)) throw std::runtime_error("context size reached");

    _pendingTokens.clear();
    auto memory = llama_get_memory(_ctx);
    const int decoded = llama_memory_seq_pos_max(memory, 0) + 1;
    size_t keep = _storeChats && decoded > 0
        ? reusablePrefix(_historyTokens, _promptTokens, decoded, _recurrentState,
                         llama_memory_seq_pos_min(memory, 0)) : 0;
    // Recurrent backends may not support rolling back a partial sequence.
    if (!keep || (keep < static_cast<size_t>(decoded) && !llama_memory_seq_rm(memory, 0, keep, -1))) {
        llama_memory_clear(memory, false);
        keep = 0;
    }
    _nCtxUsed = static_cast<int>(keep);
    _historyTokens = _promptTokens;
    if (_spec != nullptr) {
        common_speculative_begin(_spec, _historyTokens);
    }

    if (!_batch) _batch = new llama_batch();
    *_batch = llama_batch_get_one(_promptTokens.data() + keep,
                                  static_cast<int32_t>(_promptTokens.size() - keep));
    LOGi("Prompt: %zu cached, %d to decode", keep, _batch->n_tokens);
}

bool
LLMInference::_isValidUtf8(const char *response) {
    if (!response) {
        return true;
    }
    const unsigned char *bytes = (const unsigned char *) response;
    int num;
    while (*bytes != 0x00) {
        if ((*bytes & 0x80) == 0x00) {
            num = 1;
        } else if ((*bytes & 0xE0) == 0xC0) {
            num = 2;
        } else if ((*bytes & 0xF0) == 0xE0) {
            num = 3;
        } else if ((*bytes & 0xF8) == 0xF0) {
            num = 4;
        } else {
            return false;
        }
        bytes += 1;
        for (int i = 1; i < num; ++i) {
            if ((*bytes & 0xC0) != 0x80) {
                return false;
            }
            bytes += 1;
        }
    }
    return true;
}

std::string
LLMInference::_emitToken(llama_token token) {
    bool is_eog = llama_vocab_is_eog(llama_model_get_vocab(_model), token);
    if (is_eog) {
        if (_storeChats && !_response.empty()) {
            addChatMessage(_response.c_str(), "assistant");
        }
        _response.clear();
        _pendingTokens.clear();
        return "[EOG]";
    }

    std::string piece = common_token_to_piece(_ctx, token, true);

    static const std::vector<std::string> stop_sequences = {
        "<turn|", "<|turn_end|>", "<turn_end|>", "<start_of_turn>", "<end_of_turn>", "###", "System instruction:"
    };

    // A new stop marker can only overlap the end of the prior text.
    static const size_t overlap = std::max_element(stop_sequences.begin(), stop_sequences.end(),
        [](const auto& a, const auto& b) { return a.size() < b.size(); })->size() - 1;
    const size_t start = _response.size() > overlap ? _response.size() - overlap : 0;
    _cacheResponseTokens += piece;
    _stopWindow.assign(_response, start, std::string::npos);
    _stopWindow += _cacheResponseTokens;
    for (const auto& stop : stop_sequences) {
        if (_stopWindow.find(stop) != std::string::npos) {
            if (_storeChats && !_response.empty()) {
                addChatMessage(_response.c_str(), "assistant");
            }
            _response.clear();
            _cacheResponseTokens.clear();
            _pendingTokens.clear();
            return "[EOG]";
        }
    }

    if (_isValidUtf8(_cacheResponseTokens.c_str())) {
        _response += _cacheResponseTokens;
        std::string valid_utf8_piece = _cacheResponseTokens;
        _cacheResponseTokens.clear();
        return valid_utf8_piece;
    }

    return "";
}

std::string
LLMInference::completionLoop() {
    auto start = ggml_time_us();

    llama_token nextOut;
    if (_pendingTokens.empty()) {
        uint32_t contextSize = llama_n_ctx(_ctx);
        // Only speculative verification may have advanced and rolled back the KV tail.
        if (_spec) _nCtxUsed = llama_memory_seq_pos_max(llama_get_memory(_ctx), 0) + 1;
        if (_nCtxUsed + _batch->n_tokens > (int)contextSize) {
            throw std::runtime_error("context size reached");
        }

        const int32_t maxBatch = std::max<int32_t>(1, static_cast<int32_t>(llama_n_batch(_ctx)));
        if (_batch->n_tokens > maxBatch) {
            // Chunk large prompts (e.g., web search or long history) to fit n_batch
            const int32_t totalTokens = _batch->n_tokens;
            for (int32_t offset = 0; offset < totalTokens; offset += maxBatch) {
                const int32_t count = std::min(maxBatch, totalTokens - offset);
                // Sequence zero, positions inferred from the current KV tail.
                auto chunk = llama_batch_get_one(_batch->token + offset, count);
                if (llama_decode(_ctx, chunk) != 0) {
                    _historyTokens.clear();
                    throw std::runtime_error("llama_decode() failed");
                }
            }
        } else if (llama_decode(_ctx, *_batch) != 0) {
            _historyTokens.clear();
            throw std::runtime_error("llama_decode() failed");
        }
        _nCtxUsed += _batch->n_tokens;

        llama_token id_tgt = llama_sampler_sample(_sampler, _ctx, -1);
        const llama_vocab *vocab = llama_model_get_vocab(_model);

        if (llama_vocab_is_eog(vocab, id_tgt)) {
            _currToken = id_tgt;
            _batch->token = &_currToken;
            _batch->n_tokens = 1;
            return _emitToken(id_tgt);
        }

        bool drafted = false;
        if (!_isFirstToken && _spec != nullptr &&
            _nCtxUsed + _specParams.draft.n_max + 2 < (int)contextSize) {
            llama_tokens draft = common_speculative_draft(_spec, _specParams, _historyTokens, id_tgt);
            // Verify only the tokens budgeted by the context guard above.
            if (draft.size() > static_cast<size_t>(_specParams.draft.n_max)) {
                draft.resize(_specParams.draft.n_max);
            }
            if (!draft.empty()) {
                llama_pos pos_base = _nCtxUsed;
                llama_batch v_batch = llama_batch_init(static_cast<int32_t>(1 + draft.size()), 0, 1);
                common_batch_add(v_batch, id_tgt, pos_base, { 0 }, true);
                for (size_t i = 0; i < draft.size(); ++i) {
                    common_batch_add(v_batch, draft[i], pos_base + 1 + static_cast<llama_pos>(i), { 0 }, true);
                }

                if (llama_decode(_ctx, v_batch) == 0) {
                    drafted = true;
                    _historyTokens.push_back(id_tgt);

                    uint16_t n_accepted = 0;
                    llama_token next_tok = LLAMA_TOKEN_NULL;
                    for (size_t i = 0; i < draft.size(); ++i) {
                        llama_token sampled = llama_sampler_sample(_sampler, _ctx, static_cast<int32_t>(i));
                        if (sampled == draft[i]) {
                            n_accepted++;
                            _pendingTokens.push_back(draft[i]);
                            _historyTokens.push_back(draft[i]);
                        } else {
                            next_tok = sampled;
                            break;
                        }
                    }

                    if (next_tok == LLAMA_TOKEN_NULL) {
                        next_tok = llama_sampler_sample(_sampler, _ctx, static_cast<int32_t>(draft.size()));
                    }

                    llama_pos pos_keep_end = pos_base + 1 + static_cast<llama_pos>(n_accepted);
                    if (n_accepted < draft.size() &&
                        !llama_memory_seq_rm(llama_get_memory(_ctx), 0, pos_keep_end, -1)) {
                        llama_batch_free(v_batch);
                        _historyTokens.clear();
                        throw std::runtime_error("Unable to roll back speculative tokens");
                    }
                    common_speculative_accept(_spec, n_accepted);

                    _pendingTokens.push_back(next_tok);
                    _historyTokens.push_back(next_tok);
                    _currToken = next_tok;
                }
                llama_batch_free(v_batch);
            }
        }

        nextOut = id_tgt;
        if (!drafted) {
            _historyTokens.push_back(id_tgt);
            _currToken = id_tgt;
        }

        _batch->token = &_currToken;
        _batch->n_tokens = 1;
    } else {
        nextOut = _pendingTokens.front();
        _pendingTokens.pop_front();
    }

    if (_isFirstToken) {
        _isFirstToken = false;
    } else {
        auto end = ggml_time_us();
        _responseGenerationTime += (end - start);
        _responseNumTokens += 1;
    }

    return _emitToken(nextOut);
}

void
LLMInference::stopCompletion() {
    if (_storeChats && !_response.empty()) {
        addChatMessage(_response.c_str(), "assistant");
    }
    _response.clear();
    _cacheResponseTokens.clear();
    _pendingTokens.clear();
}

LLMInference::~LLMInference() {
    for (llama_chat_message &message: _messages) {
        free(const_cast<char *>(message.role));
        free(const_cast<char *>(message.content));
    }
    if (_spec) common_speculative_free(_spec);
    if (_ctx) llama_free(_ctx);
    if (_model) llama_model_free(_model);
    delete _batch;
    if (_sampler) llama_sampler_free(_sampler);
}

std::string
LLMInference::benchModel(int pp, int tg, int pl, int nr) {
    _historyTokens.clear(); // Benchmark batches overwrite the conversation KV.
    g_batch     = llama_batch_init(pp, 0, pl);
    auto pp_avg = 0.0;
    auto tg_avg = 0.0;
    auto pp_std = 0.0;
    auto tg_std = 0.0;

    int i, j;
    int nri;
    for (nri = 0; nri < nr; nri++) {
        common_batch_clear(g_batch);
        const int n_tokens = pp;
        for (i = 0; i < n_tokens; i++) {
            common_batch_add(g_batch, 1, i, { 0 }, false);
        }
        g_batch.logits[g_batch.n_tokens - 1] = true;
        llama_memory_clear(llama_get_memory(this->_ctx), false);

        const auto t_pp_start = ggml_time_us();
        if (llama_decode(this->_ctx, g_batch) != 0) {
            LOGe("llama_decode() failed during prompt processing");
        }
        const auto t_pp_end = ggml_time_us();

        llama_memory_clear(llama_get_memory(this->_ctx), false);
        const auto t_tg_start = ggml_time_us();
        for (i = 0; i < tg; i++) {
            common_batch_clear(g_batch);
            for (j = 0; j < pl; j++) {
                common_batch_add(g_batch, 0, i, { j }, true);
            }
            if (llama_decode(this->_ctx, g_batch) != 0) {
                LOGe("llama_decode() failed during text generation");
            }
        }
        const auto t_tg_end = ggml_time_us();

        llama_memory_clear(llama_get_memory(this->_ctx), false);

        const auto t_pp = double(t_pp_end - t_pp_start) / 1000000.0;
        const auto t_tg = double(t_tg_end - t_tg_start) / 1000000.0;
        const auto speed_pp = double(pp) / t_pp;
        const auto speed_tg = double(pl * tg) / t_tg;

        pp_avg += speed_pp;
        tg_avg += speed_tg;
        pp_std += speed_pp * speed_pp;
        tg_std += speed_tg * speed_tg;
    }

    llama_batch_free(g_batch);

    pp_avg /= double(nr);
    tg_avg /= double(nr);

    if (nr > 1) {
        pp_std = sqrt(pp_std / double(nr - 1) - pp_avg * pp_avg * double(nr) / double(nr - 1));
        tg_std = sqrt(tg_std / double(nr - 1) - tg_avg * tg_avg * double(nr) / double(nr - 1));
    } else {
        pp_std = 0;
        tg_std = 0;
    }

    char model_desc[128];
    llama_model_desc(this->_model, model_desc, sizeof(model_desc));
    const auto model_size     = double(llama_model_size(this->_model)) / 1024.0 / 1024.0 / 1024.0;
    const auto model_n_params = double(llama_model_n_params(this->_model)) / 1e9;

    std::stringstream result;
    result << std::setprecision(3);
    result << "Model: " << model_desc << " | " << model_size << " GiB | " << model_n_params << "B params\n";
    result << "PP " << pp << ": " << pp_avg << " +/- " << pp_std << " t/s\n";
    result << "TG " << tg << ": " << tg_avg << " +/- " << tg_std << " t/s\n";
    return result.str();
}
