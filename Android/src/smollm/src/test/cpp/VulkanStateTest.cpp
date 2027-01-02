// From the patched llama.cpp tree with GGML_VULKAN=ON and the build in build/bin:
// c++ -std=c++17 -Iggml/include -Iggml/src ../smollm/src/test/cpp/VulkanStateTest.cpp -Lbuild/bin -lggml-vulkan -lggml-base -o vk-state
// LD_LIBRARY_PATH=build/bin ./vk-state  (set GGML_VK_VISIBLE_DEVICES=0 for lavapipe)
#include "ggml-backend-impl.h"
#include "ggml-vulkan.h"
#include <algorithm>
#include <cstdio>
#include <vector>

// The write and the later read use different views of the same recurrent state.
// Neither view is a graph input of the other.
static bool stateViews(ggml_backend_t vk, bool writeFirst) {
    auto * ctx = ggml_init({1 << 20, nullptr, true});
    auto * graph = ggml_new_graph(ctx);
    auto * state = ggml_new_tensor_1d(ctx, GGML_TYPE_F32, 128);
    auto * in = ggml_new_tensor_1d(ctx, GGML_TYPE_F32, 64);
    auto * src = ggml_view_1d(ctx, state, 64, 0);
    auto * dst = ggml_view_1d(ctx, state, 64, 0);
    ggml_build_forward_expand(graph, src);
    ggml_build_forward_expand(graph, dst);
    // Two stages leave an independent op that the optimizer can move across a dependent one.
    auto * next = ggml_scale(ctx, ggml_scale(ctx, in, 1), 2);
    auto * write = ggml_cpy(ctx, writeFirst ? next : in, dst);
    auto * read = writeFirst ? ggml_scale(ctx, src, 3) : ggml_add(ctx, src, next);
    ggml_build_forward_expand(graph, writeFirst ? write : read);
    ggml_build_forward_expand(graph, writeFirst ? read : write);
    auto buf = ggml_backend_alloc_ctx_tensors(ctx, vk);
    ggml_backend_buffer_clear(buf, 0);
    std::vector<float> data(64, 1);
    ggml_backend_tensor_set(in, data.data(), 0, ggml_nbytes(in));
    vk->iface.graph_optimize(vk, graph);
    const auto status = ggml_backend_graph_compute(vk, graph);
    ggml_backend_tensor_get(read, data.data(), 0, ggml_nbytes(read));
    const float expected = writeFirst ? 6 : 2;
    std::printf("state %s expected %.0f, got %.0f\n", writeFirst ? "write/read" : "read/write", expected, data.front());
    ggml_backend_buffer_free(buf);
    ggml_free(ctx);
    return status == GGML_STATUS_SUCCESS &&
           std::all_of(data.begin(), data.end(), [=](float x) { return x == expected; });
}

// Rows are contiguous, but the live prefix of each head is shorter than its capacity.
static bool stridedHeads(ggml_backend_t vk, int n, bool experts) {
    constexpr int k = 128, m = 64, capacity = 128, heads = 2;
    auto * ctx = ggml_init({1 << 20, nullptr, true});
    auto * graph = ggml_new_graph(ctx);
    auto * cache = ggml_new_tensor_3d(ctx, GGML_TYPE_F16, k, capacity, heads);
    auto * a = ggml_view_3d(ctx, cache, k, m, heads, cache->nb[1], cache->nb[2], 0);
    auto * b = ggml_new_tensor_3d(ctx, GGML_TYPE_F32, k, experts ? 1 : n, experts ? n : heads);
    auto * ids = experts ? ggml_new_tensor_2d(ctx, GGML_TYPE_I32, 1, n) : nullptr;
    auto * out = experts ? ggml_mul_mat_id(ctx, a, b, ids) : ggml_mul_mat(ctx, a, b);
    ggml_build_forward_expand(graph, out);
    auto buf = ggml_backend_alloc_ctx_tensors(ctx, vk);
    std::vector<ggml_fp16_t> weights(ggml_nelements(cache), 0);
    for (int h = 0; h < heads; ++h) {
        std::fill_n(weights.begin() + h * capacity * k, m * k, ggml_fp32_to_fp16(float(h + 1)));
    }
    std::vector<float> x(ggml_nelements(b), 1.0f);
    ggml_backend_tensor_set(cache, weights.data(), 0, ggml_nbytes(cache));
    ggml_backend_tensor_set(b, x.data(), 0, ggml_nbytes(b));
    if (experts) {
        std::vector<int32_t> select(n, 1);
        ggml_backend_tensor_set(ids, select.data(), 0, ggml_nbytes(ids));
    }
    const auto status = ggml_backend_graph_compute(vk, graph);
    std::vector<float> result(ggml_nelements(out));
    ggml_backend_tensor_get(out, result.data(), 0, ggml_nbytes(out));
    std::printf("%s n=%d second head expected %d, got %.0f\n", experts ? "mul_mat_id" : "mul_mat", n, 2*k, result.back());
    ggml_backend_buffer_free(buf);
    ggml_free(ctx);
    for (size_t i = 0; i < result.size(); ++i) {
        if (result[i] != (experts || i >= static_cast<size_t>(m * n) ? 2*k : k)) return false;
    }
    return status == GGML_STATUS_SUCCESS;
}

int main() {
    if (ggml_backend_vk_get_device_count() == 0) return 77;
    auto vk = ggml_backend_vk_init(0);
    bool ok = true;
    for (bool flag : {true, false}) {
        ok &= stateViews(vk, flag);
        for (int n : {1, 16}) ok &= stridedHeads(vk, n, flag);
    }
    ggml_backend_free(vk);
    return ok ? 0 : 1;
}
