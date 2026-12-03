# Julian Ramiro Carranza
**Libreta universitaria:** 1132516
**Entrega de cambios de Recuperatorio de Parcial 2** · 03/12/2026

**Decisión:** `PanelModel` guarda solo estado de origen (flota completa, id seleccionado y filtro en `SavedStateHandle`, ids revisados en SQLite) y deriva lista, contador y ficha; `FleetRepository` valida la ronda (`RoundValidator`) antes de reemplazar la copia SQLite.
**Síntoma:** `detail` guardaba una copia del `Robot`, por eso con G1-02 abierto al pasar de A a B la ficha seguía mostrando Recepción 76 %; y `rows` era a la vez flota y lista visible, así que filtrar habría perdido unidades.
**Prueba 1:** entrada ronda A → B con G1-02 abierto y filtro activo; acción Actualizar flota y rotar; resultado: ficha Ascensor 22 %, lista filtrada y filtro conservado (capturas 1–3).
**Prueba 2:** entrada ronda `invalida` (AMR-03 145 %); acción Actualizar flota y reiniciar la app sin red; resultado: «Ronda rechazada: AMR-03 informa batería 145 %…» y se mantiene la ronda B con G1-02 ✓ Revisada (capturas 6–7).
Además: revisada persiste tras actualizar y reiniciar sin red (4–5); ronda `vacia` aceptada y ficha cerrada (8).
