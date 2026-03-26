package ru.maxprih.cartservice.assembler;

import org.springframework.hateoas.EntityModel;
import org.springframework.hateoas.Link;
import org.springframework.hateoas.server.RepresentationModelAssembler;
import org.springframework.stereotype.Component;
import ru.maxprih.cartservice.dto.CartItemResponse;
import ru.maxprih.cartservice.dto.CartResponse;

@Component
public class CartModelAssembler implements RepresentationModelAssembler<CartResponse, EntityModel<CartResponse>> {

    @Override
    public EntityModel<CartResponse> toModel(CartResponse cart) {
        EntityModel<CartResponse> model = EntityModel.of(cart,
                Link.of("/api/cart").withSelfRel(),
                Link.of("/api/cart/items").withRel("addItem"),
                Link.of("/api/cart").withRel("clear")
        );
        for (CartItemResponse item : cart.items()) {
            model.add(Link.of("/api/cart/items/" + item.bookId()).withRel("removeItem"));
        }
        return model;
    }
}
