#include <jni.h>
#include "llama.h"
#include "mtmd.h"
#include "mtmd-helper.h"
#include <memory>
#include <string>
#include <vector>
#include <stdexcept>
#include <mutex>

namespace {
using std::runtime_error;
template<class T, void(*freeFn)(T*)>
using Handle = std::unique_ptr<T, decltype(freeFn)>;

struct Engine {
    Handle<llama_model, llama_model_free> model{nullptr,llama_model_free};
    Handle<mtmd_context, mtmd_free> vision{nullptr,mtmd_free};
    Handle<llama_context, llama_free> context{nullptr,llama_free};
    Engine(const std::string &file, const std::string &projector) {
        static std::once_flag init;
        std::call_once(init, [] { llama_backend_init(); });
        auto mp = llama_model_default_params();
        mp.n_gpu_layers = 0;
        mp.use_mmap = true;
        model.reset(llama_model_load_from_file(file.c_str(), mp));
        if (!model) throw runtime_error("PaddleOCR-VL GGUF load failed");
        auto vp = mtmd_context_params_default();
        vp.n_threads = 4;
        vp.use_gpu = vp.warmup = false;
        vision.reset(mtmd_init_from_file(projector.c_str(), model.get(), vp));
        if (!vision || !mtmd_support_vision(vision.get())) throw runtime_error("Invalid visual projector");
        auto cp = llama_context_default_params();
        cp.n_ctx = 4096;
        cp.n_threads = cp.n_threads_batch = 4;
        cp.n_batch = 512;
        context.reset(llama_init_from_model(model.get(), cp));
        if (!context) throw runtime_error("PaddleOCR-VL context initialization failed");
    }

    std::string recognize(int w, int h, const unsigned char *rgb, std::string prompt) {
        auto ctx = context.get();
        auto vl = vision.get();
        llama_memory_clear(llama_get_memory(ctx), true);
        Handle<mtmd_bitmap, mtmd_bitmap_free> image(mtmd_bitmap_init(w,h,rgb), mtmd_bitmap_free);
        Handle<mtmd_input_chunks, mtmd_input_chunks_free> chunks(mtmd_input_chunks_init(), mtmd_input_chunks_free);
        const mtmd_bitmap *bitmap = image.get();
        const auto pos = prompt.find("<image>");
        if (pos == std::string::npos) throw runtime_error("Missing image marker");
        prompt.replace(pos,7,mtmd_default_marker());
        mtmd_input_text input{prompt.c_str(),false,true};
        if (!bitmap || !chunks || mtmd_tokenize(vl,chunks.get(),&input,&bitmap,1))
            throw runtime_error("Image tokenization failed");
        const auto size = mtmd_helper_get_n_tokens(chunks.get());
        if (size >= 4095) throw runtime_error("Image exceeds context window");
        llama_pos past = 0;
        if (mtmd_helper_eval_chunks(vl,ctx,chunks.get(),0,0,512,true,&past))
            throw runtime_error("Image encoding failed");
        Handle<llama_sampler, llama_sampler_free> sampler(llama_sampler_init_greedy(),llama_sampler_free);
        const auto vocab = llama_model_get_vocab(model.get());
        std::string result;
        std::vector<char> buf(512);
        for (size_t i=size; i<4096; ++i) {
            auto token = llama_sampler_sample(sampler.get(),ctx,-1);
            if (llama_vocab_is_eog(vocab,token)) return result;
            int len = llama_token_to_piece(vocab,token,buf.data(),buf.size(),0,false);
            if (len < 0) {
                buf.resize(-len);
                len = llama_token_to_piece(vocab,token,buf.data(),buf.size(),0,false);
            }
            if (len < 0) throw runtime_error("Token decoding failed");
            result.append(buf.data(),len);
            if (result.size() >= 128) {
                const size_t n=result.size();
                if (result.compare(n-64,64,result,n-128,64)==0) throw runtime_error("Repeated output; crop the image");
            }
            auto batch = llama_batch_get_one(&token,1);
            batch.pos = &past;
            if (llama_decode(ctx,batch)) throw runtime_error("OCR decoding failed");
            ++past;
        }
        throw runtime_error("Output exceeds context window");
    }
};

std::string str(JNIEnv *env, jstring value) {
    const char *ptr = env->GetStringUTFChars(value,nullptr);
    if (!ptr) throw runtime_error("Missing input");
    std::string result(ptr);
    env->ReleaseStringUTFChars(value,ptr);
    return result;
}
void fail(JNIEnv *env,const char *msg) {
    if (!env->ExceptionCheck()) env->ThrowNew(env->FindClass("java/lang/IllegalStateException"),msg);
}
}
#define JNI_METHOD(name) Java_com_mathboard_nativeapp_network_PaddleVlOcrEngine_##name
extern "C" JNIEXPORT jlong JNICALL JNI_METHOD(load)(JNIEnv *env,jobject,jstring file,jstring projector) {
    try { return reinterpret_cast<jlong>(new Engine(str(env,file),str(env,projector))); }
    catch (const std::exception &e) { fail(env,e.what()); }
    catch (...) { fail(env,"Native load failed"); }
    return 0;
}
extern "C" JNIEXPORT void JNICALL JNI_METHOD(unload)(JNIEnv *,jobject,jlong id) {
    delete reinterpret_cast<Engine *>(id);
}
extern "C" JNIEXPORT jbyteArray JNICALL JNI_METHOD(infer)(JNIEnv *env,jobject,jlong id,jint w,jint h,jbyteArray bytes,jstring prompt) {
    try {
        if (!id || w<1 || h<1 || w>1280 || h>1280 || env->GetArrayLength(bytes)!=w*h*3)
            throw runtime_error("Invalid RGB dimensions");
        std::vector<unsigned char> rgb(w*h*3);
        env->GetByteArrayRegion(bytes,0,rgb.size(),reinterpret_cast<jbyte*>(rgb.data()));
        if (env->ExceptionCheck()) return nullptr;
        auto text = reinterpret_cast<Engine*>(id)->recognize(w,h,rgb.data(),str(env,prompt));
        auto out = env->NewByteArray(text.size());
        if (out) env->SetByteArrayRegion(out,0,text.size(),reinterpret_cast<const jbyte*>(text.data()));
        return out;
    } catch (const std::exception &e) { fail(env,e.what()); }
      catch (...) { fail(env,"Native inference failed"); }
    return nullptr;
}
