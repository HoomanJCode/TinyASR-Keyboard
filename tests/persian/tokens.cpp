#include "llama.h"
#include <iostream>
#include <string>
#include <vector>
#include <cassert>

int main(int argc,char **argv){
    llama_log_set([](ggml_log_level,const char *,void *){},nullptr);
    llama_backend_init();
    for(int i=1;i<argc;++i){
        auto p=llama_model_default_params();p.vocab_only=true;
        auto model=llama_model_load_from_file(argv[i],p);
        assert(model);
        auto v=llama_model_get_vocab(model);
        bool q=std::string(argv[i]).find("Qwen")!=std::string::npos;
        std::string passage="می‌روم که کتاب بخوانم.";
        std::string input=q?"<|im_start|>user\n"+passage+"<|im_end|>\n<|im_start|>assistant\n<think>\n\n</think>\n\n":
            "<start_of_turn>user\n"+passage+"<end_of_turn>\n<start_of_turn>model\n";
        std::vector<llama_token> t(384);
        int n=llama_tokenize(v,input.data(),input.size(),t.data(),t.size(),true,true);
        assert(n>0);
        std::cout<<(q?"Qwen":"Gemma")<<" vocab="<<llama_vocab_n_tokens(v)<<" bos="<<llama_vocab_get_add_bos(v)
            <<" autoEOS="<<llama_vocab_get_add_eos(v)<<" eos="<<llama_vocab_eos(v)<<"\n";
        std::string roundtrip;
        int turns=0;
        for(int j=0;j<n;++j){
            char b[256];
            int len=llama_token_to_piece(v,t[j],b,sizeof(b),0,true);
            assert(len>=0);
            std::string piece(b,len);
            roundtrip+=piece;
            std::cout<<t[j]<<" ";
            if(piece==(q?"<|im_end|>":"<end_of_turn>")){
                assert(llama_vocab_is_eog(v,t[j]));++turns;
            }
        }
        std::cout<<"\n"<<roundtrip<<"\n";
        assert(turns==1);
        assert(roundtrip==(q?input:"<bos>"+input));
        assert(llama_vocab_get_add_bos(v)==!q&&!llama_vocab_get_add_eos(v));
        llama_model_free(model);
    }
}
