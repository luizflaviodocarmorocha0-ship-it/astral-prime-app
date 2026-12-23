package br.com.astralprime;

import android.view.View;

/** Uma seção da Home (Início, Canais, Filmes, Séries, Buscar, Conta). */
public interface Screen {
    View view();
    /** Chamado sempre que a seção aparece. */
    void onShow();
    /** Coloca o foco no ponto de entrada da seção (ao escolher no menu). */
    void focusDefault();
    /** ▼ no menu: entra na seção pelo item mais próximo do topo. */
    default void enter() { focusDefault(); }
    /** Voltar dentro da seção; false = devolve o foco ao menu. */
    boolean onBack();
    /** A Home voltou ao primeiro plano (ex.: saiu do player). */
    void onResume();
    void onDestroy();
}
