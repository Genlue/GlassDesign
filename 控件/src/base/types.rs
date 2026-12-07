use leptos::prelude::*;

pub use glass_core::types::Size;

/// 可选的响应式布尔值：`bool`、`Signal<bool>`、`MaybeProp<bool>` 都能传。
pub type BoolProp = MaybeProp<bool>;
