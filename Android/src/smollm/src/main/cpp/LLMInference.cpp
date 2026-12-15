#include "LLMInference.h"
#include <android/log.h>
#include <cstring>
#include <iomanip>
#include <iostream>
#include <sstream>
#include <cmath>
#include <algorithm>
#include <vector>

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

    const char* preferBackend = getenv("BOX_PREFER_BACKEND");
    bool wantHtp = preferBackend != nullptr && strcmp(preferBackend, "HTP") == 0;
    std::vector<ggml_backend_dev_t> htpDevices;
    std::vector<ggml_backend_dev_t> validNonHtpDevices;
    bool hasNullDevice = false;

    for (size_t i = 0; i < ggml_backend_dev_count(); ++i) {
        ggml_backend_dev_t dev = ggml_backend_dev_get(i);
        if (dev == nullptr) {
            hasNullDevice = true;
            LOGe("backend device[%zu] is null (backend failed to initialize)", i);
            continue;
        }
        ggml_backend_reg_t reg = ggml_backend_dev_backend_reg(dev);
        const char* regName = reg ? ggml_backend_reg_name(reg) : "";
        const char* devName = ggml_backend_dev_name(dev);
        LOGi("backend device[%zu]: reg=%s name=%s", i, regName ? regName : "", devName ? devName : "");
        if (regName != nullptr && strcmp(regName, "HTP") == 0) {
            htpDevices.push_back(dev);
        } else {
            validNonHtpDevices.push_back(dev);
        }
    }

    llama_model_params model_params = llama_model_default_params();
    model_params.use_mmap = useMmap;
    model_params.use_mlock = useMlock;
    model_params.n_gpu_layers = nGpuLayers;
    std::vector<ggml_backend_dev_t> selectedDevices;
    if (wantHtp) {
        if (htpDevices.empty()) {
            LOGe("Hexagon NPU (HTP) requested, but no HTP backend device was initialized");
            throw std::runtime_error("Hexagon NPU (HTP) device unavailable on this device");
        }
        selectedDevices = htpDevices;
        // Include CPU fallback devices after HTP if available.
        for (auto* d : validNonHtpDevices) {
            ggml_backend_reg_t reg = ggml_backend_dev_backend_reg(d);
            const char* regName = reg ? ggml_backend_reg_name(reg) : "";
            if (regName != nullptr && strcmp(regName, "CPU") == 0) {
                selectedDevices.push_back(d);
            }
        }
    } else if (hasNullDevice && !validNonHtpDevices.empty()) {
        // Filter out null devices left by failed HTP init so llama_model_load_from_file doesn't abort.
        selectedDevices = validNonHtpDevices;
    }
    if (!selectedDevices.empty()) {
        selectedDevices.push_back(nullptr);
        model_params.devices = selectedDevices.data();
    }
    _model = llama_model_load_from_file(model_path, model_params);
    if (!_model) {
        LOGe("failed to load model from %s", model_path);
        throw std::runtime_error("loadModel() failed");
    }

    llama_context_params ctx_params = llama_context_default_params();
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

    if (enableSpeculativeDecoding) {
        if (llama_model_is_recurrent(_model) || !common_speculative_is_compat(_ctx)) {
            LOGi("Self-speculative decoding skipped: model/context does not support partial sequence removal");
        } else {
            _specParams = common_params_speculative{};
            _specParams.type = COMMON_SPECULATIVE_TYPE_NGRAM_SIMPLE;
            _specParams.n_max = 6;
            _specParams.n_min = 0;
            _specParams.ngram_size_n = 8;
            _specParams.ngram_size_m = 32;
            _specParams.ngram_min_hits = 1;
            _spec = common_speculative_init(_specParams, _ctx);
            if (_spec) {
                LOGi("Self-speculative decoding (ngram-simple) initialized");
            }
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

    if (chatTemplate == nullptr || strlen(chatTemplate) == 0) {
        _chatTemplate = llama_model_chat_template(_model, nullptr);
    } else {
        _chatTemplate = strdup(chatTemplate);
    }
    
    if (_chatTemplate != nullptr) {
        std::string tmpl(_chatTemplate);
        if (tmpl.find("gemma") != std::string::npos || 
            tmpl.find("<start_of_turn>") != std::string::npos ||
            tmpl.find("<turn|") != std::string::npos) {
            _assistantRole = "model";
        } else {
            _assistantRole = "assistant";
        }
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
        _chatTemplate,
        _messages.data(),
        _messages.size(),
        false,
        _formattedMessages.data(),
        _formattedMessages.size()
    );
    if (new_len > (int)_formattedMessages.size()) {
        _formattedMessages.resize(new_len);
        new_len = llama_chat_apply_template(
            _chatTemplate,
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
    _kvTokens = tokens;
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
    _promptTokens.clear();
    _historyTokens.clear();
    _kvTokens.clear();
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
LLMInference::startCompletion(const char *query) {
    if (!_storeChats) {
        _formattedMessages.clear();
        _formattedMessages = std::vector<char>(llama_n_ctx(_ctx));
    }
    _responseGenerationTime = 0;
    _responseNumTokens = 0;
    _isFirstToken = true;
    _response.clear();
    _cacheResponseTokens.clear();
    
    std::vector<llama_token> fullTokens;
    std::string queryString(query);
    if (queryString.find("<turn|") != std::string::npos || queryString.find("<start_of_turn>") != std::string::npos) {
         fullTokens = common_tokenize(llama_model_get_vocab(_model), queryString, true, true);
    } else {
        addChatMessage(query, "user");

        int new_len = llama_chat_apply_template(
            _chatTemplate,
            _messages.data(),
            _messages.size(),
            true,
            _formattedMessages.data(),
            _formattedMessages.size()
        );
        if (new_len > (int)_formattedMessages.size()) {
            _formattedMessages.resize(new_len);
            new_len = llama_chat_apply_template(
                _chatTemplate,
                _messages.data(),
                _messages.size(),
                true,
                _formattedMessages.data(),
                _formattedMessages.size()
            );
        }
        
        if (new_len < 0) {
            LOGe("llama_chat_apply_template() failed, using fallback formatting");
            std::stringstream fallback;
            for (auto &msg : _messages) {
                fallback << msg.role << ": " << msg.content << "\n";
            }
            fallback << _assistantRole << ":";
            std::string prompt = fallback.str();
            fullTokens = common_tokenize(llama_model_get_vocab(_model), prompt, true, true);
        } else {
            std::string prompt(_formattedMessages.begin(), _formattedMessages.begin() + new_len);
            fullTokens = common_tokenize(llama_model_get_vocab(_model), prompt, true, true);
        }
    }

    size_t commonPrefix = 0;
    while (commonPrefix < _kvTokens.size() && commonPrefix < fullTokens.size() &&
           _kvTokens[commonPrefix] == fullTokens[commonPrefix]) {
        commonPrefix++;
    }

    llama_memory_t mem = llama_get_memory(_ctx);
    if (commonPrefix < _kvTokens.size()) {
        bool trimmed = false;
        if (!llama_model_is_recurrent(_model) && commonPrefix > 0) {
            trimmed = llama_memory_seq_rm(mem, 0, static_cast<llama_pos>(commonPrefix), -1);
        }
        if (!trimmed) {
            llama_memory_clear(mem, true);
            commonPrefix = 0;
        }
        _kvTokens.resize(commonPrefix);
    }

    if (commonPrefix == fullTokens.size() && commonPrefix > 0) {
        size_t keep = commonPrefix - 1;
        bool trimmed = !llama_model_is_recurrent(_model) && keep > 0 &&
            llama_memory_seq_rm(mem, 0, static_cast<llama_pos>(keep), -1);
        if (!trimmed) {
            llama_memory_clear(mem, true);
            keep = 0;
        }
        _kvTokens.resize(keep);
        commonPrefix = keep;
    }

    _promptTokens.assign(fullTokens.begin() + commonPrefix, fullTokens.end());
    if (_sampler != nullptr) {
        llama_sampler_reset(_sampler);
    }

    _pendingTokens.clear();
    _historyTokens = fullTokens;
    if (_spec != nullptr) {
        common_speculative_begin(_spec, _historyTokens);
    }

    delete _batch;
    _batch = new llama_batch();
    _batch->token = _promptTokens.data();
    _batch->n_tokens = _promptTokens.size();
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

    std::string current_full = _response + _cacheResponseTokens + piece;
    for (const auto& stop : stop_sequences) {
        if (current_full.find(stop) != std::string::npos) {
            if (_storeChats && !_response.empty()) {
                addChatMessage(_response.c_str(), "assistant");
            }
            _response.clear();
            _pendingTokens.clear();
            return "[EOG]";
        }
    }

    _cacheResponseTokens += piece;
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

    if (_pendingTokens.empty()) {
        uint32_t contextSize = llama_n_ctx(_ctx);
        _nCtxUsed = llama_memory_seq_pos_max(llama_get_memory(_ctx), 0) + 1;
        if (_nCtxUsed + _batch->n_tokens > (int)contextSize) {
            throw std::runtime_error("context size reached");
        }

        const int32_t maxBatch = std::max<int32_t>(1, static_cast<int32_t>(llama_n_batch(_ctx)));
        if (_batch->n_tokens > maxBatch) {
            // Chunk large prompts (e.g., web search or long history) to fit n_batch
            const int32_t totalTokens = _batch->n_tokens;
            const llama_token *tokens = _batch->token;
            for (int32_t offset = 0; offset < totalTokens; offset += maxBatch) {
                int32_t chunkLen = std::min<int32_t>(maxBatch, totalTokens - offset);
                llama_batch chunkBatch = llama_batch_init(chunkLen, 0, 1);
                for (int32_t i = 0; i < chunkLen; ++i) {
                    bool needLogits = (offset + i == totalTokens - 1);
                    common_batch_add(chunkBatch, tokens[offset + i], _nCtxUsed + offset + i, { 0 }, needLogits);
                }
                int rc = llama_decode(_ctx, chunkBatch);
                llama_batch_free(chunkBatch);
                if (rc < 0) {
                    throw std::runtime_error("llama_decode() failed");
                }
            }
        } else {
            if (llama_decode(_ctx, *_batch) < 0) {
                throw std::runtime_error("llama_decode() failed");
            }
        }
        if (_batch->token != nullptr && _batch->n_tokens > 0) {
            _kvTokens.insert(_kvTokens.end(), _batch->token, _batch->token + _batch->n_tokens);
        }

        llama_token id_tgt = llama_sampler_sample(_sampler, _ctx, -1);
        const llama_vocab *vocab = llama_model_get_vocab(_model);

        if (llama_vocab_is_eog(vocab, id_tgt)) {
            _currToken = id_tgt;
            _batch->token = &_currToken;
            _batch->n_tokens = 1;
            return _emitToken(id_tgt);
        }

        bool drafted = false;
        if (_spec != nullptr && _nCtxUsed + _specParams.n_max + 2 < (int)contextSize) {
            llama_tokens draft = common_speculative_draft(_spec, _specParams, _historyTokens, id_tgt);
            if (!draft.empty()) {
                llama_pos pos_base = llama_memory_seq_pos_max(llama_get_memory(_ctx), 0) + 1;
                llama_batch v_batch = llama_batch_init(static_cast<int32_t>(1 + draft.size()), 0, 1);
                common_batch_add(v_batch, id_tgt, pos_base, { 0 }, true);
                for (size_t i = 0; i < draft.size(); ++i) {
                    common_batch_add(v_batch, draft[i], pos_base + 1 + static_cast<llama_pos>(i), { 0 }, true);
                }

                if (llama_decode(_ctx, v_batch) == 0) {
                    drafted = true;
                    _pendingTokens.push_back(id_tgt);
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
                    llama_memory_seq_rm(llama_get_memory(_ctx), 0, pos_keep_end, -1);
                    common_speculative_accept(_spec, n_accepted);

                    _kvTokens.push_back(id_tgt);
                    for (uint16_t i = 0; i < n_accepted; ++i) {
                        _kvTokens.push_back(draft[i]);
                    }

                    _pendingTokens.push_back(next_tok);
                    _historyTokens.push_back(next_tok);
                    _currToken = next_tok;
                }
                llama_batch_free(v_batch);
            }
        }

        if (!drafted) {
            _pendingTokens.push_back(id_tgt);
            _historyTokens.push_back(id_tgt);
            _currToken = id_tgt;
        }

        _batch->token = &_currToken;
        _batch->n_tokens = 1;
    }

    llama_token nextOut = _pendingTokens.front();
    _pendingTokens.pop_front();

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
